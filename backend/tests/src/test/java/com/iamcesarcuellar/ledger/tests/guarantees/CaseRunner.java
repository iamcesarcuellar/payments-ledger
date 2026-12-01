package com.iamcesarcuellar.ledger.tests.guarantees;

import com.iamcesarcuellar.ledger.testing.Scenario;
import com.iamcesarcuellar.ledger.testing.TestDatabase;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;

/**
 * Runs the cases of the guarantees on one connection of the test database (ADR 128): each case in a transaction of its
 * own, rolled back whatever happens, so the scenario's rows stay as they are for the next case. A violation passes only
 * when the database refuses it with the guarantee it names: the constraint or the index the error reports, or, for a
 * trigger, its function in the error's context.
 */
final class CaseRunner implements AutoCloseable {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{([A-Za-z]+)}");

    private final Connection connection;
    private final Map<String, Catalog.Guarantee> guarantees = new HashMap<>();
    private final Map<String, List<String>> columns = new HashMap<>();
    private final Map<String, String> values = new HashMap<>();

    CaseRunner(Scenario scenario) throws SQLException {
        this.connection = TestDatabase.connect();
        connection.setAutoCommit(true);
        try (Statement statement = connection.createStatement()) {
            // An identifier like another, with its instant (and its version) kept: rows whose instant is their
            // identifier's
            // can be copied with a new identifier and still meet that rule.
            statement.execute("""
                    CREATE FUNCTION pg_temp.id_like(source uuid) RETURNS uuid LANGUAGE sql VOLATILE AS $$
                        SELECT (substr(replace(source::text, '-', ''), 1, 13)
                            || substr(replace(gen_random_uuid()::text, '-', ''), 14, 3) || '8'
                            || substr(replace(gen_random_uuid()::text, '-', ''), 18, 15))::uuid
                    $$""");
        }
        for (Catalog.Guarantee guarantee : Catalog.guarantees(connection)) {
            guarantees.put(guarantee.id(), guarantee);
        }
        values.put("org", scenario.org.id.toString());
        scenario.ids.forEach((name, id) -> values.put(name, id.toString()));
        scenario.values.forEach(values::put);
        connection.setAutoCommit(false);
    }

    Catalog.Guarantee guarantee(String id) {
        return guarantees.get(id);
    }

    /** Runs the case; answers null when it went as it should, or what went otherwise. */
    String run(Case tried) throws SQLException {
        Catalog.Guarantee guarantee = guarantees.get(tried.guarantee);
        if (guarantee == null) {
            return "the database has no guarantee " + tried.guarantee;
        }
        List<String> statements = new ArrayList<>();
        for (Case.Step step : tried.steps) {
            statements.add(sql(step));
        }
        if (tried.deferred) {
            statements.add("SET CONSTRAINTS ALL IMMEDIATE");
        }
        try (Statement statement = connection.createStatement()) {
            statement.execute("SET LOCAL statement_timeout = '30s'");
            statement.execute("SET LOCAL lock_timeout = '10s'");
            for (String sql : statements) {
                statement.execute(sql);
            }
            return tried.violation ? "the database accepted it: " + String.join("; ", statements) : null;
        } catch (PSQLException refused) {
            if (!tried.violation) {
                return "the database refused an edge it should accept: " + refused.getMessage() + " (" + statements
                        + ")";
            }
            return mismatch(guarantee, tried, refused, statements);
        } finally {
            connection.rollback();
        }
    }

    private String mismatch(Catalog.Guarantee guarantee, Case tried, PSQLException refused, List<String> statements) {
        ServerErrorMessage error = refused.getServerErrorMessage();
        String state = refused.getSQLState();
        String constraint = error == null ? null : error.getConstraint();
        String where = error == null || error.getWhere() == null ? "" : error.getWhere();
        boolean matches = switch (guarantee.kind()) {
            case "check" -> "23514".equals(state) && guarantee.name().equals(constraint);
            case "unique", "partial-unique-index", "unique-index" ->
                "23505".equals(state) && guarantee.name().equals(constraint);
            case "foreign-key" -> "23503".equals(state) && guarantee.name().equals(constraint);
            case "exclusion" -> "23P01".equals(state) && guarantee.name().equals(constraint);
            case "trigger" ->
                (tried.state == null ? List.of("23001", "23514", "P0001").contains(state) : tried.state.equals(state))
                        && where.contains(guarantee
                                        .function()
                                        .substring(guarantee.function().indexOf('.') + 1) + "(");
            default -> false;
        };
        if (matches && tried.saying != null && !refused.getMessage().contains(tried.saying)) {
            matches = false;
        }
        return matches
                ? null
                : "refused by something else: " + state + " " + (constraint == null ? "" : constraint + " ")
                        + refused.getMessage().replace('\n', ' ') + " (" + statements + ")";
    }

    private String sql(Case.Step step) throws SQLException {
        if (step instanceof Case.Raw raw) {
            return fill(raw.sql());
        }
        Case.Copy copy = (Case.Copy) step;
        List<String> names = columns(copy.table());
        for (String column : copy.sets().keySet()) {
            if (!names.contains(column)) {
                throw new IllegalArgumentException(copy.table() + " has no column " + column + " that can be written");
            }
        }
        StringBuilder select = new StringBuilder();
        for (String name : names) {
            select.append(select.isEmpty() ? "" : ", ").append(copy.sets().getOrDefault(name, "\"" + name + "\""));
        }
        return fill("INSERT INTO " + copy.table() + " (\"" + String.join("\", \"", names) + "\") SELECT " + select
                + " FROM " + copy.table() + " WHERE " + copy.where() + " LIMIT 1");
    }

    /** The columns of the table an insert may write: every column but generated and identity ones. */
    private List<String> columns(String table) throws SQLException {
        List<String> known = columns.get(table);
        if (known != null) {
            return known;
        }
        List<String> names = new ArrayList<>();
        try (Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery("""
                SELECT a.attname FROM pg_attribute a WHERE a.attrelid = '%s'::regclass AND a.attnum > 0
                AND NOT a.attisdropped AND a.attgenerated = '' AND a.attidentity = '' ORDER BY a.attnum""".formatted(table))) {
            while (rows.next()) {
                names.add(rows.getString(1));
            }
        }
        connection.rollback();
        columns.put(table, names);
        return names;
    }

    private String fill(String sql) {
        Matcher matcher = PLACEHOLDER.matcher(sql);
        StringBuilder filled = new StringBuilder();
        while (matcher.find()) {
            String value = values.get(matcher.group(1));
            if (value == null) {
                throw new IllegalArgumentException("No value for ${" + matcher.group(1) + "} in " + sql);
            }
            matcher.appendReplacement(filled, Matcher.quoteReplacement("'" + value.replace("'", "''") + "'"));
        }
        matcher.appendTail(filled);
        return filled.toString();
    }

    @Override
    public void close() throws SQLException {
        connection.close();
    }
}
