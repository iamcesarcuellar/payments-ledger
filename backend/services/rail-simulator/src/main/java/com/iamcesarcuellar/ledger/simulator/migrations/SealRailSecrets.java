package com.iamcesarcuellar.ledger.simulator.migrations;

import com.iamcesarcuellar.ledger.common.migrations.SchemaMigrations;
import com.iamcesarcuellar.ledger.common.secrets.SecretBox;
import com.iamcesarcuellar.ledger.simulator.SimulatorSecrets;
import com.iamcesarcuellar.ledger.simulator.messages.Signatures;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.LinkedHashMap;
import java.util.Map;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.migration.Context;
import org.flywaydb.core.api.migration.JavaMigration;

/**
 * Seals, once, what the simulator kept as it was (ADR 173, 174): the key of each participant enrolled by a ledger before
 * each one brought its own, derived from the old signing root as both sides derived it, and the secret of each webhook
 * receiver. Nothing is lost: each value is sealed whole, for its own row; the migration that follows refuses any value
 * that is not sealed. It runs in the transaction of its migration: all or nothing.
 */
public final class SealRailSecrets implements JavaMigration {

    private final SecretBox box;
    private final String legacyRoot;

    /** {@code legacyRoot} is the old signing root, needed only when participants were enrolled before (null if none). */
    public SealRailSecrets(SecretBox box, String legacyRoot) {
        this.box = box;
        this.legacyRoot = legacyRoot;
    }

    @Override
    public MigrationVersion getVersion() {
        return MigrationVersion.fromVersion("7");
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
        Map<String, String> enrolled = new LinkedHashMap<>();
        try (PreparedStatement query = connection.prepareStatement("""
                        SELECT id, reference FROM rail.participants
                        WHERE kind = 'ledger' AND signing_key IS NULL ORDER BY id""");
                ResultSet row = query.executeQuery()) {
            while (row.next()) {
                enrolled.put(row.getString("id"), row.getString("reference"));
            }
        }
        if (!enrolled.isEmpty() && (legacyRoot == null || legacyRoot.isBlank())) {
            throw new IllegalStateException(enrolled.size() + " participants were enrolled before each brought a key"
                    + " of its own: their keys are derived once from the old signing root, which this migration needs in"
                    + " LEDGER_RAIL_SIGNING_SECRET");
        }
        Map<Object, String> keys = new LinkedHashMap<>();
        enrolled.forEach((id, reference) -> keys.put(
                id, box.seal(Signatures.derivedKey(legacyRoot, id), SimulatorSecrets.participantKey(reference))));
        int sealed;
        try (PreparedStatement update =
                connection.prepareStatement("UPDATE rail.participants SET signing_key = ? WHERE id = ?")) {
            sealed = SchemaMigrations.write(update, keys);
        }
        Map<Object, String> unsealed = new LinkedHashMap<>();
        try (PreparedStatement secrets = connection.prepareStatement(
                "SELECT name, secret FROM receiver.receivers WHERE secret IS NOT NULL ORDER BY name")) {
            SchemaMigrations.rows(secrets).forEach((name, secret) -> {
                if (!SecretBox.isSealed(secret)) {
                    unsealed.put(name, box.seal(secret, SimulatorSecrets.receiverSecret((String) name)));
                }
            });
        }
        try (PreparedStatement update =
                connection.prepareStatement("UPDATE receiver.receivers SET secret = ? WHERE name = ?")) {
            return sealed + SchemaMigrations.write(update, unsealed);
        }
    }
}
