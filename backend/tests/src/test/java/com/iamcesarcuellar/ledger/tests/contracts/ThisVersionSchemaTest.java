package com.iamcesarcuellar.ledger.tests.contracts;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestDatabase;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The first half of make test-previous (ADR 227): this version's migration jobs bring the test database to this
 * version's schema, and start nothing. The previous version's own tests then run against it, as the version that keeps
 * serving while this one is introduced beside it.
 */
@Tag("previous")
class ThisVersionSchemaTest {

    @Test
    void migratesTheTestDatabaseToThisVersionsSchema() throws SQLException {
        TestApplication.schemaOnly();
        try (Connection connection = TestDatabase.connect();
                Statement statement = connection.createStatement();
                ResultSet ledger = statement.executeQuery(
                        "SELECT max(installed_rank), bool_and(success) FROM public.flyway_schema_history")) {
            ledger.next();
            assertThat(ledger.getInt(1))
                    .as("migrations applied to the ledger's schema")
                    .isPositive();
            assertThat(ledger.getBoolean(2)).as("every migration applied").isTrue();
            System.out.println("this version's schema: " + ledger.getInt(1) + " migrations applied to the ledger's");
        }
    }
}
