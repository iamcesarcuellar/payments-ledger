package com.iamcesarcuellar.ledger.tests.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.iamcesarcuellar.ledger.common.migrations.SchemaMigrations;
import com.iamcesarcuellar.ledger.testing.Synthetic;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestDatabase;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.postgresql.util.PSQLException;

/**
 * The database's errors leave the services and the migration jobs without the values the database tells in their
 * detail (ADR 179): an exception's message says what was refused, and the detail stays in the error's own fields. The
 * tests' application takes its connections from a pool set up as every service's; the jobs open theirs as this test
 * does. Without the setting, the driver copies the detail, value and all, into the message, where a log line or a trace
 * would carry it. The refusal is raised as a unique key's is, with the row's value in its detail: no role of the product
 * may create a table to provoke a real one.
 */
@Tag("security")
class DatabaseErrorDetailTest {

    /** The owner the jobs become exists once the database is migrated: the tests' application migrates it as it starts. */
    @BeforeAll
    static void migrated() {
        TestApplication.context();
    }

    @Test
    void theServicesPoolsKeepTheDetailOutOfTheirExceptions() throws SQLException {
        try (Connection connection = TestApplication.bean(DataSource.class).getConnection()) {
            refusedWithoutItsValue(connection);
        }
    }

    @Test
    void theMigrationJobsConnectionsKeepTheDetailOutOfTheirExceptions() throws SQLException {
        SchemaMigrations.Admin admin =
                new SchemaMigrations.Admin(TestDatabase.url(), TestDatabase.user(), TestDatabase.password());
        try (Connection connection = SchemaMigrations.connectAsOwner(admin)) {
            refusedWithoutItsValue(connection);
        }
    }

    private static void refusedWithoutItsValue(Connection connection) throws SQLException {
        String document = Synthetic.document();
        try (Statement statement = connection.createStatement()) {
            PSQLException refused = catchThrowableOfType(
                    PSQLException.class,
                    () -> statement.execute("DO $$ BEGIN RAISE EXCEPTION 'duplicate key value refused by the test'"
                            + " USING ERRCODE = 'unique_violation', DETAIL = 'Key (document_number)=(" + document
                            + ") already exists.'; END $$"));
            assertThat((Throwable) refused).as("the refusal").isNotNull();
            assertThat(refused.getSQLState()).isEqualTo("23505");
            assertThat(refused.getServerErrorMessage().getDetail())
                    .as("the detail, in the error's own fields")
                    .contains(document);
            assertThat(refused.getMessage())
                    .contains("duplicate key value refused by the test")
                    .doesNotContain(document)
                    .doesNotContain("Detail");
        }
    }
}
