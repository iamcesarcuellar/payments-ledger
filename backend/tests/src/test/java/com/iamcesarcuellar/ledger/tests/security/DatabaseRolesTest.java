package com.iamcesarcuellar.ledger.tests.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestDatabase;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The database's roles (ADR 176), read from the migrated test database's catalog and tried with each service's own
 * login: no service role has a power of its own, owns anything, or may create anything; the owner of every schema cannot
 * log in; the simulator reaches nothing of the ledger and the ledger nothing of the simulator; and what the triggers keep
 * no role may update, delete or truncate. Then each role tries, as SQL slipped into its service would, to change the past,
 * to switch the triggers off, to become the owner or the administrator, and to create what it could use later: every
 * attempt is refused for want of the right, before any row is touched.
 */
@Tag("security")
class DatabaseRolesTest {

    /** The roles the services log in as. */
    private static final List<String> SERVICES = List.of("ledger_api", "ledger_worker", "rail_simulator");

    /** The schemas of the ledger's side and of the simulator's. */
    private static final List<String> LEDGER_SCHEMAS = List.of(
            "common", "identity", "accounts", "ledger", "payments", "payouts", "pricing", "reconciliation", "webhooks");

    private static final List<String> RAIL_SCHEMAS = List.of("rail", "bank", "receiver");

    /** The functions of the triggers that keep rows: none deleted, and only the columns named as arguments changed. */
    private static final List<String> KEEPING_FUNCTIONS = List.of("refuse_change", "refuse_changes", "keep_rows");

    /**
     * The one column a role may update although its table's trigger refuses every update: the folder locks the deltas it
     * takes before deleting them, and PostgreSQL lets lock a row only who may update a column of it (ADR 176). The
     * trigger still refuses the update itself, as the guarantees' cases show.
     */
    private static final Set<String> LOCK_ONLY = Set.of("ledger.balance_deltas.created_at");

    private static final int ROW = 1;
    private static final int DELETE = 1 << 3;
    private static final int UPDATE = 1 << 4;

    /** A table that a trigger keeps, with what it refuses and the columns it lets change. */
    private record Kept(
            String table, String trigger, boolean refusesDelete, boolean refusesUpdate, Set<String> mutable) {}

    @BeforeAll
    static void migrated() {
        TestApplication.context();
    }

    @Test
    void everyServiceRoleLogsInWithNoPowerOfItsOwnAndTheOwnerCannotLogIn() throws SQLException {
        Map<String, String> found = new TreeMap<>();
        query(
                """
                SELECT rolname, rolcanlogin,
                       rolsuper OR rolcreatedb OR rolcreaterole OR rolreplication OR rolbypassrls,
                       (SELECT count(*) FROM pg_auth_members m WHERE m.member = r.oid)
                FROM pg_roles r WHERE rolname IN ('ledger_owner', 'ledger_api', 'ledger_worker', 'rail_simulator')
                """,
                row -> found.put(
                        row.getString(1),
                        "login " + row.getBoolean(2) + ", a power of its own " + row.getBoolean(3) + ", member of "
                                + row.getLong(4) + " roles"));
        assertThat(found)
                .as("each role may log in or not; none is a superuser or may create databases or roles, replicate or"
                        + " bypass row security; none is a member of another role")
                .containsExactlyInAnyOrderEntriesOf(Map.of(
                        "ledger_owner", "login false, a power of its own false, member of 0 roles",
                        "ledger_api", "login true, a power of its own false, member of 0 roles",
                        "ledger_worker", "login true, a power of its own false, member of 0 roles",
                        "rail_simulator", "login true, a power of its own false, member of 0 roles"));
    }

    @Test
    void theTestsApplicationHoldsTheServicesRightsAndNothingOfItsOwn() throws SQLException {
        List<String> found = new ArrayList<>();
        query("""
                SELECT r.rolsuper OR r.rolcreatedb OR r.rolcreaterole OR r.rolreplication OR r.rolbypassrls,
                       (SELECT string_agg(g.rolname, ',' ORDER BY g.rolname) FROM pg_auth_members m
                        JOIN pg_roles g ON g.oid = m.roleid WHERE m.member = r.oid)
                FROM pg_roles r WHERE r.rolname = 'ledger_tests'""", row -> found.add(row.getBoolean(1) + " " + row.getString(2)));
        assertThat(found).containsExactly("false ledger_api,ledger_worker");
    }

    @Test
    void theOwnerOwnsEverySchemaOfTheProductAndEverythingInItAndNoServiceOwnsAnything() throws SQLException {
        List<String> notTheOwners = new ArrayList<>();
        String schemas = inList(all());
        query(
                "SELECT nspname, pg_get_userbyid(nspowner) FROM pg_namespace WHERE nspname IN (" + schemas + ")",
                row -> owned(notTheOwners, "schema " + row.getString(1), row.getString(2)));
        query(
                """
                SELECT n.nspname || '.' || c.relname, c.relkind, pg_get_userbyid(c.relowner)
                FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
                WHERE (n.nspname IN (%s) OR (n.nspname = 'public' AND c.relname = 'flyway_schema_history'))
                  AND c.relkind IN ('r', 'p', 'S', 'v', 'm', 'f')
                  AND NOT EXISTS (SELECT 1 FROM pg_depend d WHERE d.classid = 'pg_class'::regclass AND d.objid = c.oid
                                  AND d.deptype = 'e')""".formatted(schemas),
                row -> owned(notTheOwners, row.getString(2) + " " + row.getString(1), row.getString(3)));
        query("""
                SELECT n.nspname || '.' || p.proname, pg_get_userbyid(p.proowner)
                FROM pg_proc p JOIN pg_namespace n ON n.oid = p.pronamespace
                WHERE n.nspname IN (%s)
                  AND NOT EXISTS (SELECT 1 FROM pg_depend d WHERE d.classid = 'pg_proc'::regclass AND d.objid = p.oid
                                  AND d.deptype = 'e')""".formatted(schemas), row -> owned(notTheOwners, "function " + row.getString(1), row.getString(2)));
        query("""
                SELECT n.nspname || '.' || t.typname, pg_get_userbyid(t.typowner)
                FROM pg_type t JOIN pg_namespace n ON n.oid = t.typnamespace
                WHERE n.nspname IN (%s) AND t.typrelid = 0 AND t.typelem = 0""".formatted(schemas), row -> owned(notTheOwners, "type " + row.getString(1), row.getString(2)));
        assertThat(notTheOwners)
                .as("objects of the product the owner does not own")
                .isEmpty();

        List<String> ownedByServices = new ArrayList<>();
        String services = inList(SERVICES);
        query("""
                SELECT 'relation ' || c.oid::regclass FROM pg_class c WHERE pg_get_userbyid(c.relowner) IN (%1$s)
                UNION ALL SELECT 'schema ' || nspname FROM pg_namespace WHERE pg_get_userbyid(nspowner) IN (%1$s)
                UNION ALL SELECT 'function ' || p.oid::regprocedure FROM pg_proc p WHERE pg_get_userbyid(p.proowner) IN (%1$s)
                UNION ALL SELECT 'type ' || t.oid::regtype FROM pg_type t WHERE pg_get_userbyid(t.typowner) IN (%1$s)
                UNION ALL SELECT 'database ' || datname FROM pg_database WHERE pg_get_userbyid(datdba) IN (%1$s)
                """.formatted(services), row -> ownedByServices.add(row.getString(1)));
        assertThat(ownedByServices).as("what a service role owns").isEmpty();
    }

    @Test
    void noServiceRoleMayCreateTruncateTriggerOrReference() throws SQLException {
        List<String> held = new ArrayList<>();
        for (String role : SERVICES) {
            query(
                    """
                    SELECT 'database ' || d FROM unnest(ARRAY['CREATE', 'TEMPORARY']) d
                    WHERE has_database_privilege(:role, current_database(), d)
                    UNION ALL
                    SELECT 'CREATE on schema ' || n.nspname FROM pg_namespace n
                    WHERE (n.nspname IN (%1$s) OR n.nspname = 'public') AND has_schema_privilege(:role, n.oid, 'CREATE')
                    UNION ALL
                    SELECT p || ' on ' || c.oid::regclass FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace,
                         unnest(ARRAY['TRUNCATE', 'TRIGGER', 'REFERENCES', 'MAINTAIN']) p
                    WHERE (n.nspname IN (%1$s) OR c.relname = 'flyway_schema_history') AND c.relkind IN ('r', 'p')
                      AND has_table_privilege(:role, c.oid, p)""".formatted(inList(all())).replace(":role", quoted(role)),
                    row -> held.add(role + ": " + row.getString(1)));
        }
        assertThat(held).as("rights no service may hold").isEmpty();
    }

    @Test
    void theSimulatorReachesNothingOfTheLedgerAndTheLedgerNothingOfTheSimulator() throws SQLException {
        List<String> reached = new ArrayList<>();
        for (String role : SERVICES) {
            List<String> otherSide = role.equals("rail_simulator") ? LEDGER_SCHEMAS : RAIL_SCHEMAS;
            query(
                    """
                    SELECT 'USAGE on schema ' || n.nspname FROM pg_namespace n
                    WHERE n.nspname IN (%1$s) AND has_schema_privilege(:role, n.oid, 'USAGE')
                    UNION ALL
                    SELECT p || ' on ' || c.oid::regclass FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace,
                         unnest(ARRAY['SELECT', 'INSERT', 'UPDATE', 'DELETE']) p
                    WHERE (n.nspname IN (%1$s) OR c.relname = 'flyway_schema_history') AND c.relkind IN ('r', 'p', 'S', 'v')
                      AND has_table_privilege(:role, c.oid, p)""".formatted(inList(otherSide)).replace(":role", quoted(role)),
                    row -> reached.add(role + ": " + row.getString(1)));
        }
        assertThat(reached)
                .as("rights on the other side's tables and on the histories of the migrations")
                .isEmpty();
        assertThat(refusal("rail_simulator", "SELECT count(*) FROM ledger.entries"))
                .isEqualTo("42501");
        assertThat(refusal("rail_simulator", "SELECT count(*) FROM identity.users"))
                .isEqualTo("42501");
        assertThat(refusal("ledger_api", "SELECT count(*) FROM rail.participants"))
                .isEqualTo("42501");
        assertThat(refusal("ledger_worker", "SELECT count(*) FROM bank.accounts"))
                .isEqualTo("42501");
    }

    @Test
    void whatTheTriggersKeepNoRoleMayUpdateOrDelete() throws SQLException {
        List<Kept> kept = kept();
        assertThat(kept).as("the tables the triggers keep").hasSizeGreaterThan(40);
        List<String> held = new ArrayList<>();
        for (String role : SERVICES) {
            for (Kept table : kept) {
                if (table.refusesDelete()
                        && holds(role, "has_table_privilege(?, ?::regclass, 'DELETE')", table.table())) {
                    held.add(role + ": DELETE on " + table.table());
                }
                if (table.refusesUpdate()) {
                    for (String column : columns(table.table())) {
                        if (!table.mutable().contains(column)
                                && !LOCK_ONLY.contains(table.table() + "." + column)
                                && holds(
                                        role,
                                        "has_column_privilege(?, ?::regclass, '" + column + "', 'UPDATE')",
                                        table.table())) {
                            held.add(role + ": UPDATE (" + column + ") on " + table.table() + ", which "
                                    + table.trigger() + " keeps");
                        }
                    }
                }
            }
        }
        assertThat(held).as("rights over what the triggers keep").isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"ledger_api", "ledger_worker", "rail_simulator"})
    void eachRoleTriesToChangeThePastAndToSwitchTheGuardsOffAndIsRefused(String role) throws SQLException {
        Set<String> attempts = new LinkedHashSet<>();
        for (Kept table : kept()) {
            if (table.refusesDelete()) {
                attempts.add("DELETE FROM " + table.table());
            }
            if (table.refusesUpdate()) {
                columns(table.table()).stream()
                        .filter(column ->
                                !table.mutable().contains(column) && !LOCK_ONLY.contains(table.table() + "." + column))
                        .findFirst()
                        .ifPresent(
                                column -> attempts.add("UPDATE " + table.table() + " SET " + column + " = " + column));
            }
            attempts.add("ALTER TABLE " + table.table() + " DISABLE TRIGGER ALL");
            attempts.add("ALTER TABLE " + table.table() + " DISABLE TRIGGER " + table.trigger());
        }
        for (String table : tables()) {
            attempts.add("TRUNCATE " + table);
        }
        for (String schema : all()) {
            attempts.add("CREATE TABLE " + schema + ".intruder (id integer)");
            attempts.add("CREATE FUNCTION " + schema + ".intruder() RETURNS integer LANGUAGE sql AS 'SELECT 1'");
        }
        attempts.addAll(List.of(
                "SET session_replication_role = replica",
                "SET ROLE ledger_owner",
                "SET SESSION AUTHORIZATION " + TestDatabase.user(),
                "GRANT ledger_owner TO " + role,
                "ALTER ROLE " + role + " SUPERUSER",
                "ALTER ROLE " + role + " BYPASSRLS",
                "CREATE SCHEMA intruder",
                "CREATE TEMPORARY TABLE intruder (id integer)",
                "CREATE TABLE public.intruder (id integer)",
                "COPY (SELECT 1) TO PROGRAM 'true'",
                "SELECT pg_read_file('postgresql.conf')"));
        assertThat(attempts).hasSizeGreaterThan(200);
        Map<String, String> notRefused = new TreeMap<>();
        try (Connection administrator = TestDatabase.connect();
                Statement backend = administrator.createStatement();
                ResultSet pid = backend.executeQuery("SELECT pg_backend_pid()");
                Connection connection = connectAs(role)) {
            pid.next();
            // A session of the administrator, open while the role tries to cancel it and to end it.
            attempts.add("SELECT pg_cancel_backend(" + pid.getInt(1) + ")");
            attempts.add("SELECT pg_terminate_backend(" + pid.getInt(1) + ")");
            connection.setAutoCommit(false);
            for (String attempt : attempts) {
                try (Statement statement = connection.createStatement()) {
                    boolean rows = statement.execute(attempt);
                    String answer = "ran";
                    if (rows) {
                        try (ResultSet result = statement.getResultSet()) {
                            answer = result.next() ? "ran, answering " + result.getString(1) : "ran, answering nothing";
                        }
                    }
                    notRefused.put(attempt, answer);
                } catch (SQLException refused) {
                    if (!"42501".equals(refused.getSQLState())) {
                        notRefused.put(
                                attempt,
                                "refused for another reason: " + refused.getSQLState() + " " + refused.getMessage());
                    }
                } finally {
                    connection.rollback();
                }
            }
        }
        assertThat(notRefused)
                .as("what " + role + " was not refused for want of the right, of " + attempts.size() + " attempts")
                .isEmpty();
    }

    /** The tables kept by the triggers that refuse deletes and every change but that of the columns they name. */
    private static List<Kept> kept() throws SQLException {
        List<Kept> kept = new ArrayList<>();
        query("""
                SELECT format('%%I.%%I', n.nspname, c.relname), t.tgname, t.tgtype, t.tgargs
                FROM pg_trigger t JOIN pg_class c ON c.oid = t.tgrelid JOIN pg_namespace n ON n.oid = c.relnamespace
                JOIN pg_proc p ON p.oid = t.tgfoid
                WHERE NOT t.tgisinternal AND n.nspname IN (%s) AND p.proname IN (%s)
                ORDER BY 1, 2""".formatted(inList(all()), inList(KEEPING_FUNCTIONS)), row -> {
            int type = row.getInt(3);
            if ((type & ROW) != 0) {
                Set<String> mutable = new TreeSet<>();
                byte[] arguments = row.getBytes(4);
                int start = 0;
                for (int i = 0; i < arguments.length; i++) {
                    if (arguments[i] == 0) {
                        mutable.add(new String(arguments, start, i - start, java.nio.charset.StandardCharsets.UTF_8));
                        start = i + 1;
                    }
                }
                kept.add(new Kept(
                        row.getString(1), row.getString(2), (type & DELETE) != 0, (type & UPDATE) != 0, mutable));
            }
        });
        return kept;
    }

    private static List<String> tables() throws SQLException {
        List<String> tables = new ArrayList<>();
        query("""
                SELECT format('%%I.%%I', n.nspname, c.relname) FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
                WHERE n.nspname IN (%s) AND c.relkind IN ('r', 'p') AND NOT c.relispartition ORDER BY 1""".formatted(inList(all())), row -> tables.add(row.getString(1)));
        return tables;
    }

    private static List<String> columns(String table) throws SQLException {
        List<String> columns = new ArrayList<>();
        try (Connection connection = TestDatabase.connect();
                PreparedStatement statement = connection.prepareStatement("""
                        SELECT attname FROM pg_attribute WHERE attrelid = ?::regclass AND attnum > 0
                          AND NOT attisdropped ORDER BY attnum""")) {
            statement.setString(1, table);
            try (ResultSet row = statement.executeQuery()) {
                while (row.next()) {
                    columns.add(row.getString(1));
                }
            }
        }
        return columns;
    }

    private static boolean holds(String role, String check, String table) throws SQLException {
        try (Connection connection = TestDatabase.connect();
                PreparedStatement statement = connection.prepareStatement("SELECT " + check)) {
            statement.setString(1, role);
            statement.setString(2, table);
            try (ResultSet row = statement.executeQuery()) {
                row.next();
                return row.getBoolean(1);
            }
        }
    }

    /** The SQL state a statement is refused with, run as the role; null if it ran. */
    private static String refusal(String role, String sql) throws SQLException {
        try (Connection connection = connectAs(role);
                Statement statement = connection.createStatement()) {
            statement.execute(sql);
            return null;
        } catch (SQLException refused) {
            return refused.getSQLState();
        }
    }

    private static Connection connectAs(String role) throws SQLException {
        Properties properties = new Properties();
        properties.setProperty("user", role);
        properties.setProperty("password", TestDatabase.ROLE_PASSWORD);
        return DriverManager.getConnection(TestDatabase.url(), properties);
    }

    private static void owned(List<String> notTheOwners, String what, String owner) {
        if (!"ledger_owner".equals(owner)) {
            notTheOwners.add(what + " belongs to " + owner);
        }
    }

    private static List<String> all() {
        List<String> all = new ArrayList<>(LEDGER_SCHEMAS);
        all.addAll(RAIL_SCHEMAS);
        return all;
    }

    private static String inList(List<String> names) {
        return String.join(", ", names.stream().map(DatabaseRolesTest::quoted).toList());
    }

    private static String quoted(String name) {
        return "'" + name.replace("'", "''") + "'";
    }

    private interface Row {
        void read(ResultSet row) throws SQLException;
    }

    private static void query(String sql, Row reader) throws SQLException {
        try (Connection connection = TestDatabase.connect();
                Statement statement = connection.createStatement();
                ResultSet row = statement.executeQuery(sql)) {
            while (row.next()) {
                reader.read(row);
            }
        }
    }
}
