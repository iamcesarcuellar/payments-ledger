package com.iamcesarcuellar.ledger.tests.guarantees;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Scenario;
import com.iamcesarcuellar.ledger.testing.TestDatabase;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The scenario and the fixture leave a row in every table, and their rows are written to
 * {@code tests/target/scenario-rows.txt} (a few per table, the scenario's own first) for whoever writes a new case.
 */
@Tag("guarantees")
@Order(1) // Before the tests that run the worker's jobs over the whole database (RunOrder).
class ScenarioRowsTest {

    @Test
    void theScenarioAndTheFixtureLeaveARowInEveryTable() throws SQLException, IOException {
        Scenario scenario = Fixture.load();
        List<String> empty = new ArrayList<>();
        StringBuilder rows = new StringBuilder("The scenario's organization: " + scenario.org.id + "\n");
        scenario.ids.forEach((name, id) ->
                rows.append("  ${").append(name).append("} = ").append(id).append('\n'));
        scenario.values.forEach((name, value) ->
                rows.append("  ${").append(name).append("} = ").append(value).append('\n'));
        try (Connection connection = TestDatabase.connect();
                Statement statement = connection.createStatement()) {
            for (Catalog.Table table : Catalog.tables(connection)) {
                boolean scoped = hasColumn(connection, table, "organization_id");
                String order = scoped ? " ORDER BY (organization_id = '" + scenario.org.id + "') DESC" : "";
                rows.append("\n== ").append(table.id()).append('\n');
                int count = 0;
                try (ResultSet row = statement.executeQuery("SELECT * FROM " + table.id() + order + " LIMIT 4")) {
                    ResultSetMetaData meta = row.getMetaData();
                    while (row.next()) {
                        count++;
                        StringBuilder line = new StringBuilder("  -");
                        for (int column = 1; column <= meta.getColumnCount(); column++) {
                            String value = row.getString(column);
                            if (value != null && value.length() > 90) {
                                value = value.substring(0, 90) + "...";
                            }
                            line.append(' ')
                                    .append(meta.getColumnName(column))
                                    .append('=')
                                    .append(value)
                                    .append(';');
                        }
                        rows.append(line).append('\n');
                    }
                }
                if (count == 0) {
                    empty.add(table.id());
                }
            }
        }
        Path target = Path.of(System.getProperty("ledger.tests.summary", "target/test-summary.txt"))
                .getParent()
                .resolve("scenario-rows.txt");
        Files.writeString(target, rows.toString(), StandardCharsets.UTF_8);
        assertThat(empty).as("tables the scenario and the fixture leave empty").isEmpty();
    }

    private static boolean hasColumn(Connection connection, Catalog.Table table, String column) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet row = statement.executeQuery("""
                SELECT EXISTS (SELECT 1 FROM pg_attribute WHERE attrelid = '%s'::regclass AND attname = '%s')""".formatted(table.id(), column))) {
            row.next();
            return row.getBoolean(1);
        }
    }
}
