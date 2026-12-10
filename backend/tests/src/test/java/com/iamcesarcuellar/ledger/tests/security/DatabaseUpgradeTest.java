package com.iamcesarcuellar.ledger.tests.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.iamcesarcuellar.ledger.api.migrations.LedgerMigrations;
import com.iamcesarcuellar.ledger.common.migrations.SchemaMigrations;
import com.iamcesarcuellar.ledger.common.secrets.SecretBox;
import com.iamcesarcuellar.ledger.payments.rail.simulator.RailSignatures;
import com.iamcesarcuellar.ledger.simulator.messages.Signatures;
import com.iamcesarcuellar.ledger.simulator.migrations.RailMigrations;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestDatabase;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The move to the database's roles and to sealed secrets on a database as the services left it (ADR 173, 174, 176): a
 * database of its own on the test server, migrated by the administrator as the services migrated it before, with a
 * webhook's secret, an enrollment in the rail and a receiver's secret kept as they were. The two migration jobs then
 * refuse to go on without the old signing root rather than lose a key; with it, every object passes to the owner, every
 * secret is sealed once, the keys the ledger and the simulator derive for a participant are still the same key, and
 * nothing is lost. Run again, they change nothing; with a new active key, they seal everything again under it.
 */
@Tag("security")
class DatabaseUpgradeTest {

    private static final String NAME = "ledger_test_upgrade";
    private static final String ROOT = "rail-signing-tests-only";
    private static final String PARTICIPANT = "100001";
    private static final String WEBHOOK_SECRET = "whsec_kept-as-it-was-before-of-the-tests";
    private static final String RECEIVER_SECRET = "whsec_receiver-kept-as-it-was-of-the-tests";
    private static final Map<String, String> LEDGER_PASSWORDS =
            Map.of("ledger_api", TestDatabase.ROLE_PASSWORD, "ledger_worker", TestDatabase.ROLE_PASSWORD);
    private static final Map<String, String> RAIL_PASSWORDS = Map.of("rail_simulator", TestDatabase.ROLE_PASSWORD);

    private static SchemaMigrations.Admin admin;

    @BeforeAll
    static void create() throws SQLException {
        // The roles belong to the server: the tests' own migration made them, as the jobs did on the first database.
        TestApplication.context();
        try (Connection connection = TestDatabase.connect();
                Statement statement = connection.createStatement()) {
            statement.execute("DROP DATABASE IF EXISTS " + NAME + " WITH (FORCE)");
            statement.execute("CREATE DATABASE " + NAME);
        }
        String url = TestDatabase.url();
        String upgrade = url.replace("/" + TestDatabase.NAME + "?", "/" + NAME + "?");
        if (upgrade.equals(url)) {
            throw new IllegalStateException("The test database's address does not name " + TestDatabase.NAME);
        }
        admin = new SchemaMigrations.Admin(upgrade, TestDatabase.user(), TestDatabase.password());
    }

    @AfterAll
    static void drop() throws SQLException {
        try (Connection connection = TestDatabase.connect();
                Statement statement = connection.createStatement()) {
            statement.execute("DROP DATABASE IF EXISTS " + NAME + " WITH (FORCE)");
        }
    }

    @Test
    void aDatabaseAsItWasPassesToTheRolesAndSealsEverySecretOnceWithNothingLost() throws Exception {
        // The database as the services left it: their migrations until then, run by the administrator.
        Flyway.configure()
                .dataSource(admin.url(), admin.user(), admin.password())
                .locations("classpath:db/migration")
                .defaultSchema("public")
                .target("39")
                .cleanDisabled(true)
                .load()
                .migrate();
        Flyway.configure()
                .dataSource(admin.url(), admin.user(), admin.password())
                .locations("classpath:db/rail")
                .schemas("rail")
                .defaultSchema("rail")
                .createSchemas(true)
                .target("5")
                .cleanDisabled(true)
                .load()
                .migrate();
        UUID organization;
        UUID endpoint;
        try (Connection connection = connect()) {
            connection.setAutoCommit(false);
            UUID user = (UUID) single(connection, """
                    INSERT INTO identity.users (email, display_name, password_hash)
                    VALUES ('kept-as-it-was@example.com', 'Kept as it was', '{noop}synthetic') RETURNING id""");
            organization = (UUID) single(
                    connection,
                    "INSERT INTO identity.organizations (name) VALUES ('Kept as it was (synthetic)') RETURNING id");
            execute(
                    connection,
                    "INSERT INTO identity.memberships (organization_id, user_id, role) VALUES ('" + organization
                            + "', '" + user + "', 'owner')");
            endpoint = (UUID) single(connection, """
                    INSERT INTO webhooks.endpoints (id, organization_id, url, description, event_types, status,
                        status_changed_at, status_changed_by, secret, secret_rotated_at, created_at, created_by)
                    SELECT id, '%1$s', 'https://11.22.33.44/synthetic-hook', 'Synthetic destination kept as it was',
                        ARRAY['payment.completed'], 'active', now(), '%2$s', '%3$s', now(), uuid_extract_timestamp(id),
                        '%2$s'
                    FROM (SELECT uuidv7() AS id) made RETURNING id""".formatted(organization, user, WEBHOOK_SECRET));
            execute(
                    connection,
                    "INSERT INTO payments.rail_participants (organization_id, participant_id, enrolled_at)"
                            + " VALUES ('" + organization + "', '" + PARTICIPANT + "', now())");
            execute(
                    connection,
                    "INSERT INTO rail.participants (id, kind, name, reference, delivery_url) VALUES ('"
                            + PARTICIPANT + "', 'ledger', 'Kept as it was (synthetic)', '" + organization
                            + "', 'http://127.0.0.1:9/rail/v1')");
            execute(
                    connection,
                    "INSERT INTO receiver.receivers (name, secret, secret_updated_at, fail_next, slow_next,"
                            + " slow_seconds, created_at) VALUES ('kept-receiver', '" + RECEIVER_SECRET
                            + "', now(), 0, 0, 10,"
                            + " now())");
            connection.commit();
        }

        // Without the old root, or with a blank one, from which anybody could derive every key, each job refuses to go
        // on rather than lose a participant's key.
        for (String root : new String[] {null, " "}) {
            assertThatThrownBy(() -> LedgerMigrations.run(admin, TestApplication.LEDGER_BOX, root, LEDGER_PASSWORDS))
                    .hasStackTraceContaining("LEDGER_RAIL_SIGNING_SECRET");
        }
        LedgerMigrations.run(admin, TestApplication.LEDGER_BOX, ROOT, LEDGER_PASSWORDS);
        for (String root : new String[] {null, " "}) {
            assertThatThrownBy(() -> railJob(TestApplication.RAIL_BOX, root))
                    .hasStackTraceContaining("LEDGER_RAIL_SIGNING_SECRET");
        }
        railJob(TestApplication.RAIL_BOX, ROOT);

        List<String> sealed = sealedValues(organization, endpoint);
        assertThat(sealed).allSatisfy(value -> assertThat(value).startsWith("v1.tests-1."));
        String railKey =
                TestApplication.LEDGER_BOX.open(sealed.get(1), "payments.rail_keys.signing_key:" + organization);
        assertThat(TestApplication.LEDGER_BOX.open(sealed.get(0), "webhooks.endpoints.secret:" + endpoint))
                .isEqualTo(WEBHOOK_SECRET);
        assertThat(railKey)
                .isEqualTo(RailSignatures.derivedKey(ROOT, PARTICIPANT))
                .isEqualTo(Signatures.derivedKey(ROOT, PARTICIPANT));
        assertThat(TestApplication.RAIL_BOX.open(sealed.get(2), "rail.participants.signing_key:" + organization))
                .isEqualTo(railKey);
        assertThat(TestApplication.RAIL_BOX.open(sealed.get(3), "receiver.receivers.secret:kept-receiver"))
                .isEqualTo(RECEIVER_SECRET);
        assertThat(notTheOwners())
                .as("objects of the product the owner does not own")
                .isEmpty();

        // Once only: run again, the jobs migrate nothing and seal nothing again.
        LedgerMigrations.run(admin, TestApplication.LEDGER_BOX, null, LEDGER_PASSWORDS);
        railJob(TestApplication.RAIL_BOX, null);
        assertThat(sealedValues(organization, endpoint)).isEqualTo(sealed);

        // A rotation: a new key, made active; the jobs seal everything again under it, and nothing changes but that.
        SecretBox ledgerBox = SecretBox.of(
                SecretBox.parse("tests-1:dGVzdHMtb25seS1leGFtcGxlLWtleS1vZi1sZWRnZXI=,tests-2:"
                        + key("tests-only-second-key-of-ledger!")),
                "tests-2");
        SecretBox railBox = SecretBox.of(
                SecretBox.parse("tests-1:dGVzdHMtb25seS1leGFtcGxlLWtleS1vZi1hLXJhaWw=,tests-2:"
                        + key("tests-only-second-key-of-a-rail!")),
                "tests-2");
        LedgerMigrations.run(admin, ledgerBox, null, LEDGER_PASSWORDS);
        railJob(railBox, null);
        List<String> rotated = sealedValues(organization, endpoint);
        assertThat(rotated).allSatisfy(value -> assertThat(value).startsWith("v1.tests-2."));
        assertThat(ledgerBox.open(rotated.get(0), "webhooks.endpoints.secret:" + endpoint))
                .isEqualTo(WEBHOOK_SECRET);
        assertThat(ledgerBox.open(rotated.get(1), "payments.rail_keys.signing_key:" + organization))
                .isEqualTo(railKey);
        assertThat(railBox.open(rotated.get(2), "rail.participants.signing_key:" + organization))
                .isEqualTo(railKey);
        assertThat(railBox.open(rotated.get(3), "receiver.receivers.secret:kept-receiver"))
                .isEqualTo(RECEIVER_SECRET);
    }

    /** The simulator's job on this database. */
    private static void railJob(SecretBox box, String root) throws SQLException {
        RailMigrations.run(admin, box, root, RAIL_PASSWORDS);
    }

    private static String key(String thirtyTwoBytes) {
        return Base64.getEncoder().encodeToString(thirtyTwoBytes.getBytes(StandardCharsets.US_ASCII));
    }

    /** The webhook's secret, the ledger's key of the rail, the simulator's key of the participant, the receiver's. */
    private static List<String> sealedValues(UUID organization, UUID endpoint) throws SQLException {
        List<String> values = new ArrayList<>();
        try (Connection connection = connect()) {
            values.add(
                    (String) single(connection, "SELECT secret FROM webhooks.endpoints WHERE id = '" + endpoint + "'"));
            values.add((String) single(
                    connection,
                    "SELECT signing_key FROM payments.rail_keys WHERE organization_id = '" + organization + "'"));
            values.add((String)
                    single(connection, "SELECT signing_key FROM rail.participants WHERE id = '" + PARTICIPANT + "'"));
            values.add(
                    (String) single(connection, "SELECT secret FROM receiver.receivers WHERE name = 'kept-receiver'"));
        }
        return values;
    }

    private static List<String> notTheOwners() throws SQLException {
        List<String> found = new ArrayList<>();
        try (Connection connection = connect();
                PreparedStatement statement = connection.prepareStatement("""
                        SELECT c.oid::regclass::text || ' belongs to ' || pg_get_userbyid(c.relowner)
                        FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
                        WHERE (n.nspname IN ('common', 'identity', 'accounts', 'ledger', 'payments', 'payouts', 'pricing',
                                             'reconciliation', 'webhooks', 'rail', 'bank', 'receiver')
                               OR c.relname = 'flyway_schema_history')
                          AND c.relkind IN ('r', 'p', 'S', 'v', 'm') AND pg_get_userbyid(c.relowner) <> 'ledger_owner'
                        UNION ALL
                        SELECT 'schema ' || nspname || ' belongs to ' || pg_get_userbyid(nspowner) FROM pg_namespace
                        WHERE nspname IN ('common', 'identity', 'accounts', 'ledger', 'payments', 'payouts', 'pricing',
                                          'reconciliation', 'webhooks', 'rail', 'bank', 'receiver')
                          AND pg_get_userbyid(nspowner) <> 'ledger_owner'""");
                ResultSet row = statement.executeQuery()) {
            while (row.next()) {
                found.add(row.getString(1));
            }
        }
        return found;
    }

    private static Connection connect() throws SQLException {
        return DriverManager.getConnection(admin.url(), admin.user(), admin.password());
    }

    private static Object single(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet row = statement.executeQuery(sql)) {
            row.next();
            return row.getObject(1);
        }
    }

    private static void execute(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }
}
