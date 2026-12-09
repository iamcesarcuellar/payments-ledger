package com.iamcesarcuellar.ledger.tests.guarantees;

import com.iamcesarcuellar.ledger.testing.TestDatabase;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Writes target/guarantees.md from the inventory of the migrated test database (ADR 128), for {@code make
 * guarantees-doc} to copy into docs/guarantees.md. Nothing in it is written by hand: the rules and their counts are the
 * catalogue's, and the cases that try each rule are the guarantee tests'.
 */
@Tag("guarantees")
class GuaranteeDocument {

    /** The migrated database, as the inventory's test reads it: the scenario starts the application first. */
    @BeforeAll
    static void fixture() {
        Fixture.load();
    }

    @Test
    void writesTheDocumentOfTheGuarantees() throws SQLException, IOException {
        List<Catalog.Guarantee> inventory;
        List<Catalog.Table> tables;
        try (Connection connection = TestDatabase.connect()) {
            inventory = Catalog.guarantees(connection);
            tables = Catalog.tables(connection);
        }
        Map<String, Long> cases = AllCases.all().stream()
                .collect(Collectors.groupingBy(tried -> tried.guarantee, TreeMap::new, Collectors.counting()));
        Map<String, Map<String, List<Catalog.Guarantee>>> bySchema = new TreeMap<>();
        for (Catalog.Guarantee guarantee : inventory) {
            bySchema.computeIfAbsent(guarantee.schema(), schema -> new TreeMap<>())
                    .computeIfAbsent(guarantee.table(), table -> new java.util.ArrayList<>())
                    .add(guarantee);
        }
        StringBuilder text = new StringBuilder();
        text.append("# The database's guarantees\n\n")
                .append("The rules that the database enforces by itself, whatever a service does, for whoever ")
                .append("wants to know what it refuses. Written by `make guarantees-doc` from the catalogue of the ")
                .append("migrated test database; do not edit it by hand. Every guarantee below is broken on purpose ")
                .append("by at least one case of `make test-guarantees`, which checks that the refusal came from ")
                .append("that guarantee (ADR 128). The Cases columns count the cases that break a guarantee and the ")
                .append("cases that show the database accepts a value on its edge.\n\n")
                .append("Besides these, every table is tried by table: each required column left empty, its primary ")
                .append("key repeated and each foreign key of one column pointing nowhere. ADR 134 lists rules that ")
                .append("stay in the services, and why.\n\n")
                .append("| Schema | Tables | Guarantees | Cases |\n| --- | --- | --- | --- |\n");
        for (Map.Entry<String, Map<String, List<Catalog.Guarantee>>> schema : bySchema.entrySet()) {
            long rules =
                    schema.getValue().values().stream().mapToLong(List::size).sum();
            long tried = schema.getValue().values().stream()
                    .flatMap(List::stream)
                    .mapToLong(guarantee -> cases.getOrDefault(guarantee.id(), 0L))
                    .sum();
            long tableCount = tables.stream()
                    .filter(table -> table.schema().equals(schema.getKey()))
                    .count();
            text.append("| ")
                    .append(schema.getKey())
                    .append(" | ")
                    .append(tableCount)
                    .append(" | ")
                    .append(rules)
                    .append(" | ")
                    .append(tried)
                    .append(" |\n");
        }
        for (Map.Entry<String, Map<String, List<Catalog.Guarantee>>> schema : bySchema.entrySet()) {
            text.append("\n## ").append(schema.getKey()).append('\n');
            for (Map.Entry<String, List<Catalog.Guarantee>> table :
                    schema.getValue().entrySet()) {
                text.append("\n### ")
                        .append(schema.getKey())
                        .append('.')
                        .append(table.getKey())
                        .append("\n\n")
                        .append("| Guarantee | Kind | What it says | Cases |\n| --- | --- | --- | --- |\n");
                for (Catalog.Guarantee guarantee : table.getValue()) {
                    text.append("| `")
                            .append(guarantee.name())
                            .append("` | ")
                            .append(guarantee.kind())
                            .append(" | ")
                            .append(cell(guarantee))
                            .append(" | ")
                            .append(cases.getOrDefault(guarantee.id(), 0L))
                            .append(" |\n");
                }
            }
        }
        Path target = Path.of(System.getProperty("ledger.tests.summary", "target/test-summary.txt"))
                .getParent()
                .resolve("guarantees.md");
        Files.writeString(target, text.toString());
    }

    /** The rule as the catalogue gives it, on one line of a table: a trigger by its timing and its function. */
    private static String cell(Catalog.Guarantee guarantee) {
        String definition = guarantee.definition();
        if ("trigger".equals(guarantee.kind())) {
            int on = definition.indexOf(" ON ");
            int timing = definition.indexOf(guarantee.name()) + guarantee.name().length();
            String when = on > timing ? definition.substring(timing, on).trim() : "";
            definition = when.toLowerCase(java.util.Locale.ROOT) + ", runs " + guarantee.function() + "()";
        }
        return "`" + definition.replace("|", "\\|").replace("`", "'").replaceAll("\\s+", " ") + "`";
    }
}
