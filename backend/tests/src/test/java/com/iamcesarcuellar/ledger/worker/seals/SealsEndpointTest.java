package com.iamcesarcuellar.ledger.worker.seals;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.ledger.Seals;
import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Invariants;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestDatabase;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The command that verifies the sealed ledger, {@code make seals-verify}, says whether anybody altered the past by what
 * the worker's endpoint answers (ADR 83, 109): {@code ok}, which the make target reads, is true while every seal matches
 * its entries, false once a sealed line was changed, with the organization's verification naming that entry, and true
 * again once the line is put back. The line is changed in the test database with its triggers off for that session, the
 * only way to alter one.
 */
@Tag("edge-cases")
class SealsEndpointTest {

    @Test
    void theCommandSaysNotOkOnceASealedLineIsChangedAndNamesItsEntry() throws SQLException {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID entry = api.post(
                        "/api/v1/entries",
                        TestOrg.entryBody(
                                "An entry to seal",
                                organization.account("payout_bank"),
                                organization.account("capital"),
                                700),
                        Keys.fresh())
                .expect(201)
                .id();
        api.post("/api/v1/seals", null).expect(200);
        SealsEndpoint command = new SealsEndpoint(TestApplication.bean(Seals.class));
        String target = organization.id.toString();
        assertThat(command.verify("verify", target).get("ok"))
                .as("the sealed ledger as it was written")
                .isEqualTo(true);
        String line = "entry_id = '" + entry + "' AND line_no = 1";
        alter("UPDATE ledger.entry_lines SET amount = amount + 1 WHERE " + line);
        Map<String, Object> altered = command.verify("verify", target);
        assertThat(altered.get("ok")).as("a sealed line changed").isEqualTo(false);
        assertThat(altered.get("broken")).isEqualTo(1L);
        List<?> results = (List<?>) altered.get("results");
        assertThat(results).hasSize(1);
        assertThat(((Seals.Verification) results.getFirst()).mismatches())
                .as("the mismatches name the entry")
                .extracting(Seals.Mismatch::entryId)
                .contains(entry);
        alter("UPDATE ledger.entry_lines SET amount = amount - 1 WHERE " + line);
        assertThat(command.verify("verify", target).get("ok"))
                .as("the line put back")
                .isEqualTo(true);
        Invariants.hold(organization.id);
    }

    /** Changes a sealed row with the session's triggers off: the database refuses it any other way. */
    private static void alter(String update) throws SQLException {
        try (Connection connection = TestDatabase.connect();
                Statement statement = connection.createStatement()) {
            statement.execute("SET session_replication_role = replica");
            assertThat(statement.executeUpdate(update)).as(update).isEqualTo(1);
        }
    }
}
