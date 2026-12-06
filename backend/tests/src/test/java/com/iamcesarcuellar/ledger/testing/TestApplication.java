package com.iamcesarcuellar.ledger.testing;

import com.iamcesarcuellar.ledger.api.migrations.LedgerMigrations;
import com.iamcesarcuellar.ledger.common.migrations.SchemaMigrations;
import com.iamcesarcuellar.ledger.common.secrets.SecretBox;
import com.iamcesarcuellar.ledger.simulator.migrations.RailMigrations;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import org.springframework.boot.Banner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The one application of a run (ADR 130): started the first time a test needs it, shared by every test of the JVM, and
 * closed when the run ends. Before it starts, the guard checks the database (ADR 124), and the two migration jobs' work
 * runs as the jobs run it (ADR 176): the ledger's migrations, then the simulator's, as the owner of the schemas, with the
 * services' roles given the tests' passwords. The application connects as {@value TestDatabase#APPLICATION_ROLE}, a
 * role of the tests that holds what the API's role and the worker's hold and nothing more, so that every test runs the
 * product's code with the services' own rights; what a test writes or reads to set up or check a case goes through
 * {@link #jdbc()}, as the database's administrator. Its server listens on a free port of the tests' container only.
 */
public final class TestApplication {

    /** The clock of the product in every test. */
    public static final TestClock CLOCK = new TestClock();

    /** The tests' example keys (ADR 160, 173): the ledger's, as ledger-tests.yaml gives them, and the simulator's. */
    public static final SecretBox LEDGER_BOX =
            SecretBox.of(SecretBox.parse("tests-1:dGVzdHMtb25seS1leGFtcGxlLWtleS1vZi1sZWRnZXI="), "tests-1");

    public static final SecretBox RAIL_BOX =
            SecretBox.of(SecretBox.parse("tests-1:dGVzdHMtb25seS1leGFtcGxlLWtleS1vZi1hLXJhaWw="), "tests-1");

    private static ConfigurableApplicationContext context;
    private static HikariDataSource admin;
    private static JdbcClient adminJdbc;

    private TestApplication() {}

    public static synchronized ConfigurableApplicationContext context() {
        if (context == null) {
            TestDatabase.verify();
            migrate();
            SpringApplication application = new SpringApplication(TestLedgerApplication.class);
            application.setBannerMode(Banner.Mode.OFF);
            context = application.run(
                    "--spring.config.name=ledger-tests",
                    "--spring.datasource.url=" + TestDatabase.url(),
                    "--spring.datasource.username=" + TestDatabase.APPLICATION_ROLE,
                    "--spring.datasource.password=" + TestDatabase.ROLE_PASSWORD,
                    "--server.port=0",
                    "--server.address=127.0.0.1",
                    "--ledger.telemetry.export-enabled=false");
        }
        return context;
    }

    public static <T> T bean(Class<T> type) {
        return context().getBean(type);
    }

    /**
     * The tests' own access to the database, as its administrator: what a test writes or reads to set up or check a case,
     * beside the application, which connects with the services' rights.
     */
    public static synchronized JdbcClient jdbc() {
        context();
        if (adminJdbc == null) {
            HikariConfig config = new HikariConfig();
            config.setPoolName("ledger-tests-admin");
            config.setJdbcUrl(TestDatabase.url());
            config.setUsername(TestDatabase.user());
            config.setPassword(TestDatabase.password());
            config.setMaximumPoolSize(16);
            config.setConnectionTimeout(30_000);
            admin = new HikariDataSource(config);
            adminJdbc = JdbcClient.create(admin);
        }
        return adminJdbc;
    }

    /** The port the tests' server listens on. */
    public static int port() {
        return Integer.parseInt(context().getEnvironment().getRequiredProperty("local.server.port"));
    }

    static synchronized void close() {
        if (context != null) {
            context.close();
            context = null;
        }
        if (admin != null) {
            admin.close();
            admin = null;
            adminJdbc = null;
        }
    }

    /**
     * The test database migrated to this version's schema, and nothing started: what make test-previous does before the
     * previous version's tests run against it (ADR 227).
     */
    public static synchronized void schemaOnly() {
        TestDatabase.verify();
        migrate();
    }

    /**
     * What the two migration jobs do, in their order (ADR 176), then the tests' application role: a member of the API's
     * role and of the worker's, with their rights and none of its own.
     */
    private static void migrate() {
        SchemaMigrations.Admin database =
                new SchemaMigrations.Admin(TestDatabase.url(), TestDatabase.user(), TestDatabase.password());
        try {
            LedgerMigrations.run(
                    database,
                    LEDGER_BOX,
                    null,
                    Map.of("ledger_api", TestDatabase.ROLE_PASSWORD, "ledger_worker", TestDatabase.ROLE_PASSWORD));
            RailMigrations.run(database, RAIL_BOX, null, Map.of("rail_simulator", TestDatabase.ROLE_PASSWORD));
            try (Connection connection = TestDatabase.connect();
                    Statement statement = connection.createStatement()) {
                statement.execute("""
                        DO $$
                        BEGIN
                            IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'ledger_tests') THEN
                                CREATE ROLE ledger_tests LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
                            END IF;
                        END
                        $$""");
                statement.execute("GRANT ledger_api, ledger_worker TO ledger_tests");
            }
            SchemaMigrations.setPasswords(database, Map.of(TestDatabase.APPLICATION_ROLE, TestDatabase.ROLE_PASSWORD));
        } catch (SQLException failed) {
            throw new IllegalStateException("The test database could not be migrated", failed);
        }
    }
}
