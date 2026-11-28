package com.iamcesarcuellar.ledger.testing;

import org.flywaydb.core.Flyway;
import org.springframework.boot.Banner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The one application of a run (ADR 130): started the first time a test needs it, shared by every test of the JVM, and
 * closed when the run ends. Before it starts, the guard checks the database (ADR 124) and the simulator's own schemas
 * are migrated with the simulator's migrations, as the simulator does at its start, so that the guarantees of every
 * schema are there to be tried. Its server listens on a free port of the tests' container only.
 */
public final class TestApplication {

    /** The clock of the product in every test. */
    public static final TestClock CLOCK = new TestClock();

    private static ConfigurableApplicationContext context;

    private TestApplication() {
    }

    public static synchronized ConfigurableApplicationContext context() {
        if (context == null) {
            TestDatabase.verify();
            migrateSimulator();
            SpringApplication application = new SpringApplication(TestLedgerApplication.class);
            application.setBannerMode(Banner.Mode.OFF);
            context = application.run(
                    "--spring.config.name=ledger-tests",
                    "--spring.datasource.url=" + TestDatabase.url(),
                    "--spring.datasource.username=" + TestDatabase.user(),
                    "--spring.datasource.password=" + TestDatabase.password(),
                    "--server.port=0",
                    "--server.address=127.0.0.1",
                    "--ledger.telemetry.export-enabled=false");
        }
        return context;
    }

    public static <T> T bean(Class<T> type) {
        return context().getBean(type);
    }

    public static JdbcClient jdbc() {
        return bean(JdbcClient.class);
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
    }

    /** The simulator's schemas (rail, bank and receiver), migrated by its own migrations and history, as it does. */
    private static void migrateSimulator() {
        Flyway.configure()
                .dataSource(TestDatabase.url(), TestDatabase.user(), TestDatabase.password())
                .locations("classpath:db/rail")
                .schemas("rail")
                .defaultSchema("rail")
                .createSchemas(true)
                .load()
                .migrate();
    }
}
