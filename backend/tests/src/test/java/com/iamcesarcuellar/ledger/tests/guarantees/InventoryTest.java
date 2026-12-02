package com.iamcesarcuellar.ledger.tests.guarantees;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.TestDatabase;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The inventory's test (ADR 128): no guarantee of the database may be left without a case that violates it, so that
 * no future migration enters without its own; no case may name a guarantee the database does not have; and every table
 * must have a row for the criterion by table (its required columns, its primary key and its foreign keys of one column).
 */
@Tag("guarantees")
@Order(1) // Before the tests that run the worker's jobs over the whole database (RunOrder).
class InventoryTest {

    @BeforeAll
    static void fixture() {
        Fixture.load();
    }

    @Test
    void theInventoryIsNotEmpty() throws SQLException {
        try (Connection connection = TestDatabase.connect()) {
            assertThat(Catalog.guarantees(connection))
                    .as("the guarantees of a migrated database")
                    .isNotEmpty();
        }
    }

    @Test
    void everyGuaranteeOfTheDatabaseHasACaseThatViolatesIt() throws SQLException, java.io.IOException {
        Set<String> covered = AllCases.all().stream()
                .filter(tried -> tried.violation)
                .map(tried -> tried.guarantee)
                .collect(Collectors.toSet());
        try (Connection connection = TestDatabase.connect()) {
            List<Catalog.Guarantee> inventory = Catalog.guarantees(connection);
            StringBuilder listed = new StringBuilder();
            for (Catalog.Guarantee guarantee : inventory) {
                listed.append(guarantee.id())
                        .append(" | ")
                        .append(guarantee.kind())
                        .append(" | ")
                        .append(guarantee.definition())
                        .append(guarantee.function() == null ? "" : " | " + guarantee.function())
                        .append('\n');
            }
            java.nio.file.Files.writeString(
                    java.nio.file.Path.of(System.getProperty("ledger.tests.summary", "target/test-summary.txt"))
                            .getParent()
                            .resolve("guarantee-inventory.txt"),
                    listed.toString());
            List<String> missing = inventory.stream()
                    .map(Catalog.Guarantee::id)
                    .filter(id -> !covered.contains(id))
                    .sorted()
                    .toList();
            assertThat(missing)
                    .as("guarantees of the database without a case that violates them")
                    .isEmpty();
        }
    }

    @Test
    void everyCaseNamesAGuaranteeOfTheDatabase() throws SQLException {
        try (Connection connection = TestDatabase.connect()) {
            Set<String> inventory = Catalog.guarantees(connection).stream()
                    .map(Catalog.Guarantee::id)
                    .collect(Collectors.toSet());
            List<String> unknown = AllCases.all().stream()
                    .map(tried -> tried.guarantee)
                    .filter(id -> !inventory.contains(id))
                    .distinct()
                    .sorted()
                    .toList();
            assertThat(unknown)
                    .as("cases that name no guarantee of the database")
                    .isEmpty();
        }
    }

    @Test
    void everyTableHasARowForTheCriterionByTable() throws SQLException {
        try (Connection connection = TestDatabase.connect();
                Statement statement = connection.createStatement()) {
            List<String> empty = new ArrayList<>();
            for (Catalog.Table table : Catalog.tables(connection)) {
                try (ResultSet row = statement.executeQuery("SELECT EXISTS (SELECT 1 FROM " + table.id() + ")")) {
                    row.next();
                    if (!row.getBoolean(1)) {
                        empty.add(table.id());
                    }
                }
            }
            assertThat(empty).as("tables with no row to copy").isEmpty();
        }
    }
}
