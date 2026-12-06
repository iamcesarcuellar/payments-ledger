package com.iamcesarcuellar.ledger.api.migrations;

import com.iamcesarcuellar.ledger.common.environment.ExampleSecretsGuard;
import com.iamcesarcuellar.ledger.common.migrations.SchemaMigrations;
import com.iamcesarcuellar.ledger.common.migrations.SchemaMigrations.Admin;
import com.iamcesarcuellar.ledger.common.migrations.SchemaMigrations.OwnerMigration;
import com.iamcesarcuellar.ledger.common.secrets.SecretBox;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The ledger's migration job (ADR 176): run once before the API starts, from the API's image, by the stack's
 * {@code migrate} service. It logs in as the database's administrator, which no service can, runs the ledger's
 * migrations as the owner of the schemas, sets the passwords of the API's and the worker's roles, and seals again under
 * the active key every secret sealed under another (ADR 173). Its settings come from its environment:
 * {@code LEDGER_DB_URL}, {@code LEDGER_DB_ADMIN_USER}, {@code LEDGER_DB_ADMIN_PASSWORD}, {@code LEDGER_DB_API_PASSWORD},
 * {@code LEDGER_DB_WORKER_PASSWORD}, {@code LEDGER_SECRETS_KEYS}, {@code LEDGER_SECRETS_ACTIVEKEY}, and, only while
 * organizations enrolled in the rail before keep a derived key to seal, {@code LEDGER_RAIL_SIGNING_SECRET}. Outside a
 * local stack it refuses the repository's example values (ADR 160).
 */
public final class LedgerMigrations {

    private static final Logger log = LoggerFactory.getLogger(LedgerMigrations.class);

    /** The migration that creates the owner: the ones before it run as the administrator (ADR 176). */
    private static final OwnerMigration OWNER_FROM =
            new OwnerMigration("40", "39", "db/migration/V040__database_roles.sql");

    private LedgerMigrations() {}

    public static void main(String[] args) throws Exception {
        SchemaMigrations.logAs("ledger-migrations");
        Map<String, String> environment = System.getenv();
        Map<String, String> secrets = new LinkedHashMap<>();
        for (String name : new String[] {
            "LEDGER_DB_ADMIN_PASSWORD",
            "LEDGER_DB_API_PASSWORD",
            "LEDGER_DB_WORKER_PASSWORD",
            "LEDGER_SECRETS_KEYS",
            "LEDGER_RAIL_SIGNING_SECRET"
        }) {
            secrets.put(name, environment.getOrDefault(name, ""));
        }
        ExampleSecretsGuard.refuseExamples(environment.get("LEDGER_ENVIRONMENT"), secrets);
        Admin admin = new Admin(
                SchemaMigrations.required(environment, "LEDGER_DB_URL"),
                SchemaMigrations.required(environment, "LEDGER_DB_ADMIN_USER"),
                SchemaMigrations.required(environment, "LEDGER_DB_ADMIN_PASSWORD"));
        SecretBox box = SecretBox.of(
                SecretBox.parse(SchemaMigrations.required(environment, "LEDGER_SECRETS_KEYS")),
                SchemaMigrations.required(environment, "LEDGER_SECRETS_ACTIVEKEY"));
        Map<String, String> passwords = new LinkedHashMap<>();
        passwords.put("ledger_api", SchemaMigrations.required(environment, "LEDGER_DB_API_PASSWORD"));
        passwords.put("ledger_worker", SchemaMigrations.required(environment, "LEDGER_DB_WORKER_PASSWORD"));
        run(admin, box, environment.get("LEDGER_RAIL_SIGNING_SECRET"), passwords);
    }

    /** Everything the job does, in its order; also what the tests run before their application starts. */
    public static void run(Admin admin, SecretBox box, String legacyRoot, Map<String, String> passwords)
            throws SQLException {
        int ran =
                SchemaMigrations.migrate(admin, SchemaMigrations.LEDGER, OWNER_FROM, new SealSecrets(box, legacyRoot));
        SchemaMigrations.setPasswords(admin, passwords);
        int resealed = reseal(admin, box);
        log.info(
                "The ledger's schema is up to date: {} migrations ran, the passwords of {} roles were set and {} secrets"
                        + " were sealed again under the key {}",
                ran,
                passwords.size(),
                resealed,
                box.activeKey());
    }

    /** Seals again, under the active key, every secret sealed under another: after a rotation of the keys. */
    static int reseal(Admin admin, SecretBox box) throws SQLException {
        try (Connection connection = SchemaMigrations.connectAsOwner(admin)) {
            connection.setAutoCommit(false);
            int changed = reseal(connection, box);
            connection.commit();
            return changed;
        }
    }

    /** The resealing itself, in the caller's transaction: answers how many values it sealed again. */
    public static int reseal(Connection connection, SecretBox box) throws SQLException {
        int changed;
        try (PreparedStatement secrets = connection.prepareStatement(
                        "SELECT id, secret FROM webhooks.endpoints ORDER BY id FOR UPDATE");
                PreparedStatement update =
                        connection.prepareStatement("UPDATE webhooks.endpoints SET secret = ? WHERE id = ?")) {
            changed = SchemaMigrations.write(
                    update,
                    SchemaMigrations.resealed(
                            box, SchemaMigrations.rows(secrets), id -> "webhooks.endpoints.secret:" + id));
        }
        try (PreparedStatement keys = connection.prepareStatement(
                        "SELECT organization_id, signing_key FROM payments.rail_keys ORDER BY organization_id FOR UPDATE");
                PreparedStatement update = connection.prepareStatement(
                        "UPDATE payments.rail_keys SET signing_key = ? WHERE organization_id = ?")) {
            changed += SchemaMigrations.write(
                    update,
                    SchemaMigrations.resealed(
                            box, SchemaMigrations.rows(keys), id -> "payments.rail_keys.signing_key:" + id));
        }
        return changed;
    }
}
