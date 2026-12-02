package com.iamcesarcuellar.ledger.api.migrations;

import com.iamcesarcuellar.ledger.common.migrations.SchemaMigrations;
import com.iamcesarcuellar.ledger.common.secrets.SecretBox;
import com.iamcesarcuellar.ledger.payments.rail.simulator.RailSignatures;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.migration.Context;
import org.flywaydb.core.api.migration.JavaMigration;

/**
 * Seals, once, the secrets the ledger kept as they were (ADR 173, 174): every webhook destination's signing secret, and
 * the key of each organization enrolled in the rail before each one had its own, derived from the old signing root as
 * the rail derived it. Nothing is lost: each value is sealed whole, under the active key, for its own row; the migration
 * that follows refuses any value that is not sealed. It runs in the transaction of its migration: all or nothing.
 */
public final class SealSecrets implements JavaMigration {

    private final SecretBox box;
    private final String legacyRoot;

    /** {@code legacyRoot} is the old signing root, needed only when organizations were enrolled before (null if none). */
    public SealSecrets(SecretBox box, String legacyRoot) {
        this.box = box;
        this.legacyRoot = legacyRoot;
    }

    @Override
    public MigrationVersion getVersion() {
        return MigrationVersion.fromVersion("42");
    }

    @Override
    public String getDescription() {
        return "seal secrets";
    }

    @Override
    public Integer getChecksum() {
        return null;
    }

    @Override
    public boolean canExecuteInTransaction() {
        return true;
    }

    @Override
    public void migrate(Context context) throws Exception {
        seal(context.getConnection());
    }

    /** What the migration does, on a connection of its transaction; answers how many values it sealed. */
    public int seal(Connection connection) throws Exception {
        Map<Object, String> unsealed = new LinkedHashMap<>();
        try (PreparedStatement secrets =
                connection.prepareStatement("SELECT id, secret FROM webhooks.endpoints ORDER BY id")) {
            SchemaMigrations.rows(secrets).forEach((id, secret) -> {
                if (!SecretBox.isSealed(secret)) {
                    unsealed.put(id, box.seal(secret, "webhooks.endpoints.secret:" + id));
                }
            });
        }
        int sealed;
        try (PreparedStatement update =
                connection.prepareStatement("UPDATE webhooks.endpoints SET secret = ? WHERE id = ?")) {
            sealed = SchemaMigrations.write(update, unsealed);
        }
        Map<Object, String> enrolled;
        try (PreparedStatement participants = connection.prepareStatement("""
                SELECT p.organization_id, p.participant_id FROM payments.rail_participants p
                WHERE NOT EXISTS (SELECT 1 FROM payments.rail_keys k WHERE k.organization_id = p.organization_id)
                ORDER BY p.organization_id""")) {
            enrolled = SchemaMigrations.rows(participants);
        }
        if (!enrolled.isEmpty() && (legacyRoot == null || legacyRoot.isBlank())) {
            throw new IllegalStateException(enrolled.size() + " organizations were enrolled in the rail before each had"
                    + " a key of its own: their keys are derived once from the old signing root, which this migration"
                    + " needs in LEDGER_RAIL_SIGNING_SECRET");
        }
        try (PreparedStatement insert = connection.prepareStatement(
                "INSERT INTO payments.rail_keys (organization_id, signing_key, created_at) VALUES (?, ?, now())")) {
            for (Map.Entry<Object, String> organization : enrolled.entrySet()) {
                UUID id = (UUID) organization.getKey();
                insert.setObject(1, id);
                insert.setString(
                        2,
                        box.seal(
                                RailSignatures.derivedKey(legacyRoot, organization.getValue()),
                                "payments.rail_keys.signing_key:" + id));
                insert.addBatch();
            }
            if (!enrolled.isEmpty()) {
                insert.executeBatch();
            }
        }
        return sealed + enrolled.size();
    }
}
