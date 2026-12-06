package com.iamcesarcuellar.ledger.tests.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.iamcesarcuellar.ledger.api.migrations.LedgerMigrations;
import com.iamcesarcuellar.ledger.common.migrations.SchemaMigrations;
import com.iamcesarcuellar.ledger.simulator.migrations.RailMigrations;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestDatabase;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The migration jobs on a database whose administrator is not a superuser, as a managed database's is not (ADR 239): it
 * owns its database and creates roles, and the database refuses it what only a superuser may say of a role. Both jobs
 * run whole, and leave what they leave where the administrator is a superuser: the same history, with the same
 * checksums, the same owner of every object, and the same rights of every role on every object. The roles belong to the
 * server, and the tests' own migration has made them: the administrator here is given over them what a managed
 * server's gets by creating them.
 */
@Tag("security")
class ManagedDatabaseTest {

    private static final String MANAGED = "ledger_test_managed";
    private static final String ORDINARY = "ledger_test_ordinary";
    private static final String ADMINISTRATOR = "ledger_test_administrator";
    private static final Map<String, String> LEDGER_PASSWORDS =
            Map.of("ledger_api", TestDatabase.ROLE_PASSWORD, "ledger_worker", TestDatabase.ROLE_PASSWORD);
    private static final Map<String, String> RAIL_PASSWORDS = Map.of("rail_simulator", TestDatabase.ROLE_PASSWORD);

    private static final String SCHEMAS =
            "('common', 'identity', 'accounts', 'ledger', 'payments', 'payouts', 'pricing',"
                    + " 'reconciliation', 'webhooks', 'rail', 'bank', 'receiver')";

    /** Every migration each set has run, as its history keeps it. */
    private static final String HISTORY = """
            SELECT 'ledger ' || coalesce(version, 'none') || ' ' || script || ' ' || coalesce(checksum, 0) || ' ' || success
            FROM public.flyway_schema_history
            UNION ALL
            SELECT 'rail ' || coalesce(version, 'none') || ' ' || script || ' ' || coalesce(checksum, 0) || ' ' || success
            FROM rail.flyway_schema_history
            ORDER BY 1""";

    /** Every schema, table, sequence, column with rights of its own and routine: its owner, and each role's rights. */
    private static final String OBJECTS = """
            SELECT 'schema ' || nspname || ' of ' || pg_get_userbyid(nspowner) || ': '
                || coalesce((SELECT string_agg(item::text, ' ' ORDER BY item::text) FROM unnest(nspacl) item), 'none')
            FROM pg_namespace WHERE nspname IN %1$s
            UNION ALL
            SELECT relkind::text || ' ' || c.oid::regclass || ' of ' || pg_get_userbyid(relowner) || ': '
                || coalesce((SELECT string_agg(item::text, ' ' ORDER BY item::text) FROM unnest(relacl) item), 'none')
            FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
            WHERE (n.nspname IN %1$s OR c.relname = 'flyway_schema_history') AND relkind IN ('r', 'p', 'S', 'v', 'm')
            UNION ALL
            SELECT 'column ' || c.oid::regclass || '.' || attname || ': '
                || (SELECT string_agg(item::text, ' ' ORDER BY item::text) FROM unnest(attacl) item)
            FROM pg_attribute a JOIN pg_class c ON c.oid = a.attrelid JOIN pg_namespace n ON n.oid = c.relnamespace
            WHERE n.nspname IN %1$s AND attacl IS NOT NULL
            UNION ALL
            SELECT 'routine ' || p.oid::regprocedure || ' of ' || pg_get_userbyid(proowner) || ': '
                || coalesce((SELECT string_agg(item::text, ' ' ORDER BY item::text) FROM unnest(proacl) item), 'none')
            FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
            WHERE n.nspname IN %1$s
            UNION ALL
            SELECT 'database to ' || rolname || ': connect ' || has_database_privilege(rolname, current_database(), 'CONNECT')
                || ', create ' || has_database_privilege(rolname, current_database(), 'CREATE')
                || ', temporary ' || has_database_privilege(rolname, current_database(), 'TEMPORARY')
                || ', in public ' || has_schema_privilege(rolname, 'public', 'CREATE')
            FROM pg_roles WHERE rolname IN ('ledger_owner', 'ledger_api', 'ledger_worker', 'rail_simulator')
            ORDER BY 1""".formatted(SCHEMAS);

    private static SchemaMigrations.Admin administrator;

    @BeforeAll
    static void create() throws SQLException {
        TestApplication.context();
        drop();
        try (Connection connection = TestDatabase.connect();
                Statement statement = connection.createStatement()) {
            statement.execute("CREATE ROLE " + ADMINISTRATOR + " LOGIN CREATEDB CREATEROLE NOSUPERUSER PASSWORD '"
                    + TestDatabase.ROLE_PASSWORD + "'");
            statement.execute("GRANT ledger_owner, ledger_api, ledger_worker, rail_simulator TO " + ADMINISTRATOR
                    + " WITH ADMIN TRUE, SET TRUE, INHERIT TRUE");
            statement.execute("CREATE DATABASE " + MANAGED + " OWNER " + ADMINISTRATOR);
            statement.execute("CREATE DATABASE " + ORDINARY);
        }
        administrator = new SchemaMigrations.Admin(url(MANAGED), ADMINISTRATOR, TestDatabase.ROLE_PASSWORD);
    }

    @AfterAll
    static void drop() throws SQLException {
        try (Connection connection = TestDatabase.connect();
                Statement statement = connection.createStatement()) {
            statement.execute("DROP DATABASE IF EXISTS " + MANAGED + " WITH (FORCE)");
            statement.execute("DROP DATABASE IF EXISTS " + ORDINARY + " WITH (FORCE)");
            statement.execute("DROP ROLE IF EXISTS " + ADMINISTRATOR);
        }
    }

    @Test
    void theJobsLeaveTheSameDatabaseWhetherOrNotTheirAdministratorIsASuperuser() throws SQLException {
        // A role that was there with more than the product gives it, and that this administrator cannot correct: the
        // job says so and leaves the owner unprepared, so that the next one tries again.
        execute("ALTER ROLE rail_simulator BYPASSRLS");
        try {
            assertThatThrownBy(() -> migrate(administrator))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("rail_simulator");
        } finally {
            execute("ALTER ROLE rail_simulator NOBYPASSRLS");
        }

        migrate(administrator);
        SchemaMigrations.Admin superuser =
                new SchemaMigrations.Admin(url(ORDINARY), TestDatabase.user(), TestDatabase.password());
        migrate(superuser);
        List<String> history = rows(administrator, HISTORY);
        assertThat(history).hasSizeGreaterThan(50).isEqualTo(rows(superuser, HISTORY));
        assertThat(rows(administrator, OBJECTS)).hasSizeGreaterThan(100).isEqualTo(rows(superuser, OBJECTS));

        // Run again, the jobs change nothing.
        migrate(administrator);
        assertThat(rows(administrator, HISTORY)).isEqualTo(history);
    }

    /** What the two jobs do, in their order. */
    private static void migrate(SchemaMigrations.Admin admin) throws SQLException {
        LedgerMigrations.run(admin, TestApplication.LEDGER_BOX, null, LEDGER_PASSWORDS);
        RailMigrations.run(admin, TestApplication.RAIL_BOX, null, RAIL_PASSWORDS);
    }

    private static String url(String database) {
        String url = TestDatabase.url().replace("/" + TestDatabase.NAME + "?", "/" + database + "?");
        if (url.equals(TestDatabase.url())) {
            throw new IllegalStateException("The test database's address does not name " + TestDatabase.NAME);
        }
        return url;
    }

    private static void execute(String sql) throws SQLException {
        try (Connection connection = TestDatabase.connect();
                Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    /** The rows of a query of one column, asked as the server's superuser. */
    private static List<String> rows(SchemaMigrations.Admin admin, String sql) throws SQLException {
        List<String> found = new ArrayList<>();
        try (Connection connection =
                        DriverManager.getConnection(admin.url(), TestDatabase.user(), TestDatabase.password());
                Statement statement = connection.createStatement();
                ResultSet row = statement.executeQuery(sql)) {
            while (row.next()) {
                found.add(row.getString(1));
            }
        }
        return found;
    }
}
