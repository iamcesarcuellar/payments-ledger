package com.iamcesarcuellar.ledger.tests.guarantees;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.RunCounters;
import com.iamcesarcuellar.ledger.testing.TestDatabase;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestFactory;
import org.postgresql.util.PSQLException;

/**
 * The criterion by table (ADR 128), generated from the catalog for every table of the database: a copy of one of its
 * rows with each required column empty is refused naming that column; an exact copy is refused by its primary key; and
 * for each foreign key of one column, the row pointing at nothing is refused by that key (changed in place, or, where the
 * table refuses every change, as a copy with a new identity). A new table gets these tests by being migrated.
 */
@Tag("guarantees")
@Order(1) // Before the tests that run the worker's jobs over the whole database (RunOrder).
class TableTest {

    private static final List<String> MISSING_UUIDS = List.of("00000000-0000-7000-8000-00000000dead");
    private static final List<String> MISSING_TEXTS = List.of("999998", "XXX", "nobody-here");

    private static Connection connection;

    @BeforeAll
    static void start() throws SQLException {
        Fixture.load();
        connection = TestDatabase.connect();
        try (Statement statement = connection.createStatement()) {
            statement.execute("""
                    CREATE FUNCTION pg_temp.id_like(source uuid) RETURNS uuid LANGUAGE sql VOLATILE AS $$
                        SELECT (substr(replace(source::text, '-', ''), 1, 13)
                            || substr(replace(gen_random_uuid()::text, '-', ''), 14, 3) || '8'
                            || substr(replace(gen_random_uuid()::text, '-', ''), 18, 15))::uuid
                    $$""");
        }
        connection.setAutoCommit(false);
    }

    @AfterAll
    static void stop() throws SQLException {
        connection.close();
    }

    @TestFactory
    Stream<DynamicTest> everyTableRefusesAnEmptyRequiredColumnACopyOfItsKeyAndAReferenceToNothing()
            throws SQLException {
        connection.setAutoCommit(true);
        List<Catalog.Table> tables = Catalog.tables(connection);
        connection.setAutoCommit(false);
        List<DynamicTest> tests = new ArrayList<>();
        for (Catalog.Table table : tables) {
            for (String column : table.required()) {
                tests.add(DynamicTest.dynamicTest(table.id() + ": " + column + " is required", () -> {
                    RunCounters.tableCase();
                    PSQLException refused = refuse(copy(table, Map.of(column, "NULL"), false));
                    assertThat(refused.getSQLState()).as(refused.getMessage()).isEqualTo("23502");
                    assertThat(refused.getServerErrorMessage().getColumn()).isEqualTo(column);
                }));
            }
            if (table.primaryKey() != null) {
                tests.add(DynamicTest.dynamicTest(
                        table.id() + ": its primary key " + table.primaryKey() + " is unique", () -> {
                            RunCounters.tableCase();
                            PSQLException refused = refuse(copy(table, Map.of(), true));
                            assertThat(refused.getSQLState())
                                    .as(refused.getMessage())
                                    .isEqualTo("23505");
                            assertThat(refused.getServerErrorMessage().getConstraint())
                                    .isEqualTo(table.primaryKey());
                        }));
            }
            table.simpleForeignKeys()
                    .forEach((key, column) -> tests.add(DynamicTest.dynamicTest(
                            table.id() + ": " + key + " refuses " + column + " pointing at nothing", () -> {
                                RunCounters.tableCase();
                                assertThat(referenceToNothing(table, key, column))
                                        .isNull();
                            })));
        }
        return tests.stream();
    }

    private record Copy(String where, Map<String, String> sets) {}

    private static final String NOTHING = "'00000000-0000-7000-8000-00000000dead'";

    /**
     * The keys whose row cannot simply be changed in place or copied with a new identity, because its other columns are
     * named by other keys or are unique themselves: the copy that points at nothing is written out here.
     */
    private static final Map<String, Copy> WRITTEN_OUT = Map.of(
            "accounts.accounts.accounts_currency_fkey",
                    new Copy(
                            "origin = 'custom'",
                            Map.of("id", "uuidv7()", "code", "'5000.FKTEST'", "currency", "'XXX'")),
            "bank.accounts.accounts_participant_id_fkey",
                    new Copy("true", Map.of("participant_id", "'999998'", "account_number", "'9999999998'")),
            "identity.security_events.security_events_user_id_fkey",
                    new Copy("kind = 'invitation_accepted'", Map.of("id", "pg_temp.id_like(id)", "user_id", NOTHING)),
            "payments.rail_participants.rail_participants_organization_id_fkey",
                    new Copy("true", Map.of("organization_id", NOTHING, "participant_id", "'999997'")),
            "payouts.batches.batches_organization_id_fkey",
                    new Copy(
                            "true",
                            Map.of(
                                    "id",
                                    "pg_temp.id_like(id)",
                                    "organization_id",
                                    NOTHING,
                                    "message_id",
                                    "message_id || 'X'")),
            "rail.settlements.settlements_transfer_id_fkey",
                    new Copy(
                            "kind = 'transfer'",
                            Map.of("id", "pg_temp.id_like(id)", "transfer_id", NOTHING, "reference", NOTHING)),
            "reconciliation.differences.differences_undoes_id_fkey",
                    new Copy(
                            "true",
                            Map.of(
                                    "id",
                                    "pg_temp.id_like(id)",
                                    "element",
                                    "element || '-undo'",
                                    "type",
                                    "'late'",
                                    "cause",
                                    "'rail'",
                                    "undoes_id",
                                    NOTHING)),
            "reconciliation.participants.participants_organization_id_fkey",
                    new Copy("true", Map.of("organization_id", NOTHING, "participant_id", "'999996'")));

    /** Tries each value that names nothing, by update and then as a copy; answers null once the key refused one. */
    private static String referenceToNothing(Catalog.Table table, String key, String column) throws SQLException {
        Copy writtenOut = WRITTEN_OUT.get(table.id() + "." + key);
        if (writtenOut != null) {
            PSQLException refused = refuse(copy(table, writtenOut.sets(), false, writtenOut.where()));
            return "23503".equals(refused.getSQLState())
                            && key.equals(refused.getServerErrorMessage().getConstraint())
                    ? null
                    : "the key " + key + " did not refuse the written-out copy: " + refused.getMessage();
        }
        String type = type(table, column);
        List<String> candidates = type.equals("uuid") ? MISSING_UUIDS : MISSING_TEXTS;
        List<String> seen = new ArrayList<>();
        for (String candidate : candidates) {
            String value = "'" + candidate + "'::" + type;
            List<String> attempts = List.of(
                    "UPDATE " + table.id() + " SET \"" + column + "\" = " + value + " WHERE ctid = (SELECT ctid FROM "
                            + table.id() + " WHERE \"" + column + "\" IS NOT NULL LIMIT 1)",
                    copy(table, Map.of(column, value), false, "\"" + column + "\" IS NOT NULL"));
            for (String attempt : attempts) {
                try {
                    PSQLException refused = refuse(attempt);
                    if ("23503".equals(refused.getSQLState())
                            && key.equals(refused.getServerErrorMessage().getConstraint())) {
                        return null;
                    }
                    seen.add(refused.getSQLState() + " " + refused.getMessage().replace('\n', ' '));
                } catch (AssertionError accepted) {
                    seen.add(accepted.getMessage());
                }
            }
        }
        return "the key " + key + " did not refuse a reference to nothing: " + seen;
    }

    private static String copy(Catalog.Table table, Map<String, String> sets, boolean keepIdentity)
            throws SQLException {
        return copy(table, sets, keepIdentity, "true");
    }

    /**
     * The copy of one row of the table with some columns set; for a reference to nothing, a new identity too (each uuid of
     * its primary key replaced by one of the same instant) so that only the reference can be refused.
     */
    private static String copy(Catalog.Table table, Map<String, String> sets, boolean keepIdentity, String where)
            throws SQLException {
        List<String> columns = new ArrayList<>(writable(table));
        boolean newIdentity = !sets.isEmpty() && where.contains("IS NOT NULL");
        StringBuilder select = new StringBuilder();
        for (String column : columns) {
            String expression = sets.get(column);
            if (expression == null
                    && newIdentity
                    && table.primaryColumns().contains(column)
                    && type(table, column).equals("uuid")) {
                expression = "pg_temp.id_like(\"" + column + "\")";
            }
            select.append(select.isEmpty() ? "" : ", ").append(expression == null ? "\"" + column + "\"" : expression);
        }
        String overriding = "";
        if (keepIdentity) {
            for (String generated : table.generated()) {
                if (table.primaryColumns().contains(generated)) {
                    columns.add(generated);
                    select.append(", \"").append(generated).append('"');
                    overriding = " OVERRIDING SYSTEM VALUE";
                }
            }
        }
        return "INSERT INTO " + table.id() + " (\"" + String.join("\", \"", columns) + "\")" + overriding + " SELECT "
                + select + " FROM " + table.id() + " WHERE " + where + " LIMIT 1";
    }

    private static List<String> writable(Catalog.Table table) throws SQLException {
        List<String> names = new ArrayList<>();
        try (Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery("""
                SELECT a.attname FROM pg_attribute a WHERE a.attrelid = '%s'::regclass AND a.attnum > 0
                AND NOT a.attisdropped AND a.attgenerated = '' AND a.attidentity = '' ORDER BY a.attnum""".formatted(table.id()))) {
            while (rows.next()) {
                names.add(rows.getString(1));
            }
        } finally {
            connection.rollback();
        }
        return names;
    }

    private static String type(Catalog.Table table, String column) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet row = statement.executeQuery("""
                SELECT format_type(a.atttypid, a.atttypmod) FROM pg_attribute a
                WHERE a.attrelid = '%s'::regclass AND a.attname = '%s'""".formatted(table.id(), column))) {
            row.next();
            return row.getString(1);
        } finally {
            connection.rollback();
        }
    }

    /** Runs the statement, rolled back; answers the database's refusal, or fails when it accepted it. */
    private static PSQLException refuse(String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute("SET LOCAL statement_timeout = '30s'");
            statement.execute(sql);
            throw new AssertionError("The database accepted: " + sql);
        } catch (PSQLException refused) {
            return refused;
        } finally {
            connection.rollback();
        }
    }
}
