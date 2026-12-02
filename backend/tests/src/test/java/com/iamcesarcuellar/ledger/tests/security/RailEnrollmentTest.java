package com.iamcesarcuellar.ledger.tests.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import com.iamcesarcuellar.ledger.common.problem.InvalidField;
import com.iamcesarcuellar.ledger.simulator.SimulatorProperties;
import com.iamcesarcuellar.ledger.simulator.SimulatorSecrets;
import com.iamcesarcuellar.ledger.simulator.rail.Participant;
import com.iamcesarcuellar.ledger.simulator.rail.ParticipantKeys;
import com.iamcesarcuellar.ledger.simulator.rail.ParticipantRepository;
import com.iamcesarcuellar.ledger.simulator.web.AdminController;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestDatabase;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * A participant's key with the simulated rail is the one it enrolled with (ADR 174): the simulator, with its own
 * database role, keeps it sealed under its own key; the same enrollment repeated answers the same participant, and one
 * of the same reference with another key is refused and changes nothing, so whoever calls the enrollment again cannot
 * replace a key the rail took.
 */
@Tag("security")
class RailEnrollmentTest {

    private static final String DELIVERY = "http://api:8080/rail/v1";

    private static String key(String thirtyTwoBytes) {
        byte[] bytes = thirtyTwoBytes.getBytes(StandardCharsets.US_ASCII);
        assertThat(bytes).hasSize(32);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    @Test
    void aReferenceEnrolledWithAKeyIsNeverEnrolledAgainWithAnother() {
        TestApplication.context();
        JdbcClient simulator = JdbcClient.create(
                new DriverManagerDataSource(TestDatabase.url(), "rail_simulator", TestDatabase.ROLE_PASSWORD));
        ParticipantRepository participants = new ParticipantRepository(simulator);
        ParticipantKeys keys = new ParticipantKeys(participants, TestApplication.RAIL_BOX);
        AdminController admin = new AdminController(
                keys,
                participants,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                Clock.systemUTC(),
                new SimulatorProperties(null, null, null, null, null, List.of("api")));
        String reference = "SYN-" + UUID.randomUUID();
        String first = key("the first synthetic key, 32 byte");
        String another = key("another synthetic key, 32 bytes!");

        ResponseEntity<Participant> enrolled =
                admin.enroll(new AdminController.EnrollmentRequest(reference, "Synthetic", DELIVERY, first));
        assertThat(enrolled.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String id = enrolled.getBody().id();
        String sealed = TestApplication.jdbc()
                .sql("SELECT signing_key FROM rail.participants WHERE id = :id")
                .param("id", id)
                .query(String.class)
                .single();
        assertThat(sealed).startsWith("v1.tests-1.").doesNotContain(first);
        assertThat(TestApplication.RAIL_BOX.open(sealed, SimulatorSecrets.participantKey(reference)))
                .isEqualTo(first);

        ResponseEntity<Participant> repeated =
                admin.enroll(new AdminController.EnrollmentRequest(reference, "Synthetic", DELIVERY, first));
        assertThat(repeated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(repeated.getBody().id()).isEqualTo(id);

        ApiProblem refused = catchThrowableOfType(
                ApiProblem.class,
                () -> admin.enroll(new AdminController.EnrollmentRequest(reference, "Synthetic", DELIVERY, another)));
        assertThat(refused)
                .as("an enrollment of the reference with another key")
                .isNotNull();
        assertThat(refused.getStatusCode().value()).isEqualTo(400);
        assertThat((List<?>) refused.getBody().getProperties().get("errors"))
                .extracting(error -> ((InvalidField) error).pointer())
                .containsExactly("#/signingKey");
        assertThat(keys.keyOf(id))
                .hasValueSatisfying(bytes ->
                        assertThat(bytes).isEqualTo(Base64.getUrlDecoder().decode(first)));
        assertThat(TestApplication.jdbc()
                        .sql("SELECT signing_key FROM rail.participants WHERE id = :id")
                        .param("id", id)
                        .query(String.class)
                        .single())
                .as("the key kept")
                .isEqualTo(sealed);
    }
}
