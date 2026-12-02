package com.iamcesarcuellar.ledger.testing;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Properties;

/**
 * The test database, and the guard that keeps the tests away from any other (ADR 124). The tests connect only through
 * here: to the address make gives them (the test-database service of compose, on a network of its own), always with the
 * application name {@value #APPLICATION_NAME}. Before the first test, and before any connection is handed out, the guard
 * asks the server three things and refuses to go on unless all hold: the database is called {@value #NAME}, the server
 * is marked as the test one ({@code ledger.environment = test}, set on its command line by compose), and the session
 * carries the tests' application name. The development database answers none of them.
 */
public final class TestDatabase {

    /** The only database the tests run against. */
    public static final String NAME = "ledger_test";

    /** The name every connection of the tests carries, which the server shows in pg_stat_activity. */
    public static final String APPLICATION_NAME = "payments-ledger-tests";

    /** The role the tests' application connects as: a member of the API's role and of the worker's (ADR 176). */
    public static final String APPLICATION_ROLE = "ledger_tests";

    /** The password the tests give every role of the product they connect as, and their application's. */
    public static final String ROLE_PASSWORD = "database-role-tests-only";

    private static volatile boolean verified;

    private TestDatabase() {}

    /** The JDBC address, with the tests' application name. */
    public static String url() {
        String base = setting("LEDGER_TEST_DATABASE_URL", "ledger.tests.database.url");
        if (base == null) {
            throw new RefusedDatabase(
                    "No test database given: run the tests through make test (LEDGER_TEST_DATABASE_URL is unset)");
        }
        return base + (base.contains("?") ? "&" : "?") + "ApplicationName=" + APPLICATION_NAME;
    }

    public static String user() {
        String user = setting("LEDGER_TEST_DATABASE_USER", "ledger.tests.database.user");
        return user == null ? "ledger" : user;
    }

    public static String password() {
        String password = setting("LEDGER_TEST_DATABASE_PASSWORD", "ledger.tests.database.password");
        return password == null ? "" : password;
    }

    /** A new connection to the test database, after the guard has passed once. */
    public static Connection connect() throws SQLException {
        verify();
        return open();
    }

    /** Checks, once per run, that the database is the test one; refuses otherwise. */
    public static void verify() {
        if (verified) {
            return;
        }
        synchronized (TestDatabase.class) {
            if (verified) {
                return;
            }
            try (Connection connection = open();
                    Statement statement = connection.createStatement();
                    ResultSet row = statement.executeQuery("SELECT current_database(), "
                            + "current_setting('ledger.environment', true), current_setting('application_name')")) {
                row.next();
                String database = row.getString(1);
                String environment = row.getString(2);
                String application = row.getString(3);
                if (!NAME.equals(database) || !"test".equals(environment) || !APPLICATION_NAME.equals(application)) {
                    throw new RefusedDatabase("The tests refuse to run: the database they reached is " + database
                            + " (ledger.environment " + (environment == null ? "unset" : environment) + ", application "
                            + application + "), not the test database " + NAME
                            + " marked as test. Nothing was written.");
                }
            } catch (SQLException unreachable) {
                throw new RefusedDatabase("The tests refuse to run: the test database cannot be reached ("
                        + unreachable.getMessage() + ")");
            }
            verified = true;
        }
    }

    private static Connection open() throws SQLException {
        Properties properties = new Properties();
        properties.setProperty("user", user());
        properties.setProperty("password", password());
        properties.setProperty("ApplicationName", APPLICATION_NAME);
        return DriverManager.getConnection(url(), properties);
    }

    private static String setting(String environment, String property) {
        String value = System.getProperty(property);
        if (value == null || value.isBlank()) {
            value = System.getenv(environment);
        }
        return value == null || value.isBlank() ? null : value.strip();
    }

    /** The guard's refusal: the run stops before any test touches a database. */
    public static final class RefusedDatabase extends IllegalStateException {

        private static final long serialVersionUID = 1L;

        RefusedDatabase(String message) {
            super(message);
        }
    }
}
