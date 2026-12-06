package com.iamcesarcuellar.ledger.tests.edgecases;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Await;
import com.iamcesarcuellar.ledger.testing.TestDatabase;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A chart the version before created while two versions ran at once, during a change of version, is behind the
 * catalogue of the version that serves after it: the API brings it up to date while it runs, with no restart (ADR 236).
 * The chart of an organization is put one version back, as the version before would have left it, and the running API
 * takes it up again by itself.
 */
@Tag("edge-cases")
class ChartCaughtUpTest {

    @Test
    void aChartLeftBehindIsBroughtUpToDateWhileTheApiRuns() {
        TestOrg organization = TestOrg.create();
        int current = version(organization.id);
        assertThat(current)
                .as("the catalogue version of a chart the API created")
                .isPositive();
        update(organization.id, current - 1);
        Await.until(
                "the chart brought back to catalogue version " + current,
                Duration.ofSeconds(60),
                () -> version(organization.id) == current);
    }

    private static int version(UUID organizationId) {
        try (Connection connection = TestDatabase.connect();
                PreparedStatement query = connection.prepareStatement(
                        "SELECT catalogue_version FROM accounts.charts WHERE organization_id = ?")) {
            query.setObject(1, organizationId);
            try (ResultSet row = query.executeQuery()) {
                assertThat(row.next())
                        .as("the chart of organization " + organizationId)
                        .isTrue();
                return row.getInt(1);
            }
        } catch (SQLException failed) {
            throw new IllegalStateException(
                    "The chart of organization " + organizationId + " could not be read", failed);
        }
    }

    private static void update(UUID organizationId, int version) {
        try (Connection connection = TestDatabase.connect();
                PreparedStatement statement = connection.prepareStatement(
                        "UPDATE accounts.charts SET catalogue_version = ? WHERE organization_id = ?")) {
            statement.setInt(1, version);
            statement.setObject(2, organizationId);
            assertThat(statement.executeUpdate())
                    .as("the chart put one version back")
                    .isEqualTo(1);
        } catch (SQLException failed) {
            throw new IllegalStateException(
                    "The chart of organization " + organizationId + " could not be changed", failed);
        }
    }
}
