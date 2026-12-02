package com.iamcesarcuellar.ledger.payments.rail.simulator;

import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.common.web.BoundedBody;
import com.iamcesarcuellar.ledger.payments.KeyType;
import com.iamcesarcuellar.ledger.payments.StatusReason;
import com.iamcesarcuellar.ledger.payments.rail.InstantPaymentRail;
import com.iamcesarcuellar.ledger.payments.rail.RailAnswer;
import com.iamcesarcuellar.ledger.payments.rail.ReturnOrder;
import io.micrometer.observation.ObservationRegistry;
import java.net.http.HttpClient;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

/**
 * The adapter of the ledger's rail to the simulator of this repository, its only implementation. Directory
 * operations travel as signed JSON; returns and status queries as signed ISO 20022 messages (ADR 39, 42). An
 * answer without a valid signature, an error status or no answer at all is no answer: the caller keeps the
 * operation pending and the worker asks again later. It never throws for what the network does.
 */
public class SimulatorRail implements InstantPaymentRail {

    private static final Logger log = LoggerFactory.getLogger(SimulatorRail.class);

    private record Answer(int status, byte[] body) {}

    private final RestClient client;
    private final RailSignatures signatures;
    private final RailProperties properties;
    private final JsonMapper json;
    private final Clock clock;

    public SimulatorRail(
            RailProperties properties,
            RailSignatures signatures,
            JsonMapper json,
            ObservationRegistry observations,
            Clock clock) {
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout())
                .build());
        factory.setReadTimeout(properties.readTimeout());
        this.client = RestClient.builder()
                .baseUrl(properties.url())
                .requestFactory(factory)
                .observationRegistry(observations)
                .build();
        this.signatures = signatures;
        this.properties = properties;
        this.json = json;
        this.clock = clock;
    }

    @Override
    public Enrollment enroll(UUID organizationId, String name, String signingKey) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("reference", organizationId.toString());
        body.put("name", name);
        body.put("deliveryUrl", properties.inboundUrl());
        body.put("signingKey", signingKey);
        try {
            Answer answer = client.post()
                    .uri("/api/v1/participants")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(json.writeValueAsBytes(body))
                    .exchange((request, response) -> new Answer(
                            response.getStatusCode().value(),
                            BoundedBody.read(response.getBody(), BoundedBody.MESSAGE)));
            if (answer.status() == 200 || answer.status() == 201) {
                Object id = json.readValue(answer.body(), Map.class).get("id");
                return new Enrollment(id == null ? null : id.toString());
            }
            log.warn("The rail answered {} to the enrollment of organization {}", answer.status(), organizationId);
        } catch (RuntimeException unreachable) {
            log.warn(
                    "The rail did not answer the enrollment of organization {}: {}",
                    organizationId,
                    unreachable.getMessage());
        }
        return new Enrollment(null);
    }

    @Override
    public KeyRegistration registerKey(
            String participantId,
            KeyType type,
            String value,
            String accountReference,
            String holderName,
            boolean merchant) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", type.code());
        body.put("value", value);
        body.put("accountReference", accountReference);
        body.put("holderName", holderName);
        body.put("merchant", merchant);
        Answer answer =
                signed(participantId, "/rail/v1/keys", MediaType.APPLICATION_JSON_VALUE, json.writeValueAsBytes(body));
        if (answer == null) {
            return new KeyRegistration(KeyRegistration.Result.NO_ANSWER);
        }
        return new KeyRegistration(
                switch (answer.status()) {
                    case 200, 201 -> KeyRegistration.Result.DONE;
                    case 409 -> KeyRegistration.Result.TAKEN;
                    default -> KeyRegistration.Result.NO_ANSWER;
                });
    }

    @Override
    public KeyRegistration cancelKey(String participantId, KeyType type, String value) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", type.code());
        body.put("value", value);
        Answer answer = signed(
                participantId,
                "/rail/v1/keys/cancellations",
                MediaType.APPLICATION_JSON_VALUE,
                json.writeValueAsBytes(body));
        return new KeyRegistration(
                answer != null && answer.status() == 200
                        ? KeyRegistration.Result.DONE
                        : KeyRegistration.Result.NO_ANSWER);
    }

    @Override
    public RailAnswer sendReturn(String participantId, ReturnOrder order) {
        Answer answer = signed(
                participantId,
                "/rail/v1/returns",
                RailMessages.MEDIA_TYPE,
                RailMessages.paymentReturn(clock.instant(), order));
        return answer == null || answer.status() != 200
                ? RailAnswer.of(RailAnswer.Outcome.NO_ANSWER)
                : outcome(answer.body());
    }

    @Override
    public RailAnswer transferStatus(String participantId, String transactionId, String messageId) {
        return status(
                participantId,
                RailMessages.statusRequest(
                        messageId(), clock.instant(), messageId, RailMessages.PACS_008, transactionId));
    }

    @Override
    public RailAnswer returnStatus(String participantId, String returnMessageId) {
        return status(
                participantId,
                RailMessages.statusRequest(messageId(), clock.instant(), returnMessageId, RailMessages.PACS_004, null));
    }

    private RailAnswer status(String participantId, byte[] query) {
        Answer answer = signed(participantId, "/rail/v1/status-requests", RailMessages.MEDIA_TYPE, query);
        if (answer == null) {
            return RailAnswer.of(RailAnswer.Outcome.NO_ANSWER);
        }
        return switch (answer.status()) {
            case 200 -> outcome(answer.body());
            case 404 -> RailAnswer.of(RailAnswer.Outcome.NOT_FOUND);
            default -> RailAnswer.of(RailAnswer.Outcome.NO_ANSWER);
        };
    }

    /** How a pacs.002 says the operation stands: settled, rejected with its reason, or still in process. */
    static RailAnswer outcome(byte[] body) {
        RailMessages.StatusReport report = RailMessages.readStatusReport(body);
        if (report == null) {
            return RailAnswer.of(RailAnswer.Outcome.NO_ANSWER);
        }
        return switch (report.status()) {
            case "ACSC" -> RailAnswer.settled(report.settledAt());
            case "RJCT" -> RailAnswer.rejected(StatusReason.fromCodeOrOther(report.reason()));
            default -> RailAnswer.of(RailAnswer.Outcome.PENDING);
        };
    }

    /**
     * Posts a signed message and returns the answer when it carries a valid signature of the same participant
     * over the request's signature; anything else is null, as if no answer had come.
     */
    private Answer signed(String participantId, String path, String contentType, byte[] body) {
        RailSignatures.Signature signature = signatures.signRequest(participantId, "POST", path, body);
        try {
            return client.post()
                    .uri(path)
                    .header(HttpHeaders.CONTENT_TYPE, contentType)
                    .header(RailSignatures.PARTICIPANT_HEADER, signature.participant())
                    .header(RailSignatures.TIMESTAMP_HEADER, signature.timestamp())
                    .header(RailSignatures.SIGNATURE_HEADER, signature.value())
                    .body(body)
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        byte[] answer = BoundedBody.read(response.getBody(), BoundedBody.MESSAGE);
                        RailSignatures.Signature returned = new RailSignatures.Signature(
                                response.getHeaders().getFirst(RailSignatures.PARTICIPANT_HEADER),
                                response.getHeaders().getFirst(RailSignatures.TIMESTAMP_HEADER),
                                response.getHeaders().getFirst(RailSignatures.SIGNATURE_HEADER));
                        if (!participantId.equals(returned.participant())
                                || !signatures.verifyResponse(returned, status, signature.value(), answer)) {
                            log.warn(
                                    "The rail's answer {} to {} carries no valid signature; taken as no answer",
                                    status,
                                    path);
                            return null;
                        }
                        return new Answer(status, answer);
                    });
        } catch (RuntimeException unreachable) {
            log.warn("The rail did not answer {}: {}", path, unreachable.getMessage());
            return null;
        }
    }

    private static String messageId() {
        return Ids.newId().toString().replace("-", "");
    }
}
