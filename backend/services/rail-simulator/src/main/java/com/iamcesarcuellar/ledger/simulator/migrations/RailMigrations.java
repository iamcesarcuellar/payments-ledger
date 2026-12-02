package com.iamcesarcuellar.ledger.simulator.migrations;

import com.iamcesarcuellar.ledger.common.environment.ExampleSecretsGuard;
import com.iamcesarcuellar.ledger.common.migrations.SchemaMigrations;
import com.iamcesarcuellar.ledger.common.migrations.SchemaMigrations.Admin;
import com.iamcesarcuellar.ledger.common.secrets.SecretBox;
import com.iamcesarcuellar.ledger.simulator.SimulatorSecrets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The simulator's migration job (ADR 176): run once before the simulator starts, from its image, after the ledger's
 * job, which creates the roles. It logs in as the database's administrator, runs the simulator's migrations as the
 * owner of the schemas, sets the password of the simulator's role, and seals again under the active key every secret
 * sealed under another (ADR 173). Its settings come from its environment: {@code LEDGER_DB_URL},
 * {@code LEDGER_DB_ADMIN_USER}, {@code LEDGER_DB_ADMIN_PASSWORD}, {@code LEDGER_DB_SIMULATOR_PASSWORD},
 * {@code RAIL_SECRETS_KEYS}, {@code RAIL_SECRETS_ACTIVEKEY}, and, only while participants enrolled before keep a
 * derived key to seal, {@code LEDGER_RAIL_SIGNING_SECRET}. Outside a local stack it refuses the repository's example
 * values (ADR 160).
 */
public final class RailMigrations {

    private static final Logger log = LoggerFactory.getLogger(RailMigrations.class);

    private RailMigrations() {}

    public static void main(String[] args) throws Exception {
        SchemaMigrations.logAs("rail-migrations");
        Map<String, String> environment = System.getenv();
        Map<String, String> secrets = new LinkedHashMap<>();
        for (String name : new String[] {
            "LEDGER_DB_ADMIN_PASSWORD",
            "LEDGER_DB_SIMULATOR_PASSWORD",
            "RAIL_SECRETS_KEYS",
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
                SecretBox.parse(SchemaMigrations.required(environment, "RAIL_SECRETS_KEYS")),
                SchemaMigrations.required(environment, "RAIL_SECRETS_ACTIVEKEY"));
        run(
                admin,
                box,
                environment.get("LEDGER_RAIL_SIGNING_SECRET"),
                Map.of("rail_simulator", SchemaMigrations.required(environment, "LEDGER_DB_SIMULATOR_PASSWORD")));
    }

    /** Everything the job does, in its order; also what the tests run before their application starts. */
    public static void run(Admin admin, SecretBox box, String legacyRoot, Map<String, String> passwords)
            throws SQLException {
        int ran = SchemaMigrations.migrate(admin, SchemaMigrations.RAIL, null, new SealRailSecrets(box, legacyRoot));
        if (!passwords.isEmpty()) {
            SchemaMigrations.setPasswords(admin, passwords);
        }
        int resealed = reseal(admin, box);
        log.info(
                "The simulator's schemas are up to date: {} migrations ran and {} secrets were sealed again under the key"
                        + " {}",
                ran,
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
        try (PreparedStatement references = connection.prepareStatement(
                        "SELECT id, reference FROM rail.participants WHERE signing_key IS NOT NULL ORDER BY id FOR UPDATE");
                PreparedStatement keys = connection.prepareStatement(
                        "SELECT id, signing_key FROM rail.participants WHERE signing_key IS NOT NULL ORDER BY id");
                PreparedStatement update =
                        connection.prepareStatement("UPDATE rail.participants SET signing_key = ? WHERE id = ?")) {
            Map<Object, String> referenceOf = SchemaMigrations.rows(references);
            changed = SchemaMigrations.write(
                    update,
                    SchemaMigrations.resealed(
                            box,
                            SchemaMigrations.rows(keys),
                            id -> SimulatorSecrets.participantKey(referenceOf.get(id))));
        }
        try (PreparedStatement secrets = connection.prepareStatement(
                        "SELECT name, secret FROM receiver.receivers WHERE secret IS NOT NULL ORDER BY name FOR UPDATE");
                PreparedStatement update =
                        connection.prepareStatement("UPDATE receiver.receivers SET secret = ? WHERE name = ?")) {
            changed += SchemaMigrations.write(
                    update,
                    SchemaMigrations.resealed(
                            box,
                            SchemaMigrations.rows(secrets),
                            name -> SimulatorSecrets.receiverSecret((String) name)));
        }
        return changed;
    }
}
