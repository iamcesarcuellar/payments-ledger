package com.iamcesarcuellar.ledger.simulator.rail;

import com.iamcesarcuellar.ledger.common.web.BoundedBody;
import com.iamcesarcuellar.ledger.simulator.SimulatorProperties;
import com.iamcesarcuellar.ledger.simulator.messages.Messages;
import com.iamcesarcuellar.ledger.simulator.messages.Signatures;
import io.micrometer.observation.ObservationRegistry;
import java.net.http.HttpClient;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Delivers the rail's messages to a ledger participant, signed with that participant's secret, and reads its
 * answer only when the answer is signed by the same participant over this very request.
 */
@Component
public class ParticipantClient {

    private static final Logger log = LoggerFactory.getLogger(ParticipantClient.class);

    /** A signed, verified answer of a participant. */
    public record Answer(int status, byte[] body) {}

    private final RestClient client;
    private final Signatures signatures;
    private final SimulatorProperties properties;

    public ParticipantClient(SimulatorProperties properties, Signatures signatures, ObservationRegistry observations) {
        this.properties = properties;
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(properties.connectTimeout())
                .build());
        // A participant's answer is waited for up to the longest a transfer may take; later than its deadline it
        // no longer counts anyway.
        factory.setReadTimeout(Duration.ofSeconds(20));
        this.client = RestClient.builder()
                .requestFactory(factory)
                .observationRegistry(observations)
                .build();
        this.signatures = signatures;
    }

    /**
     * Posts a message to {@code path} under the participant's delivery address, only on a host the rail delivers to
     * (ADR 170), a participant enrolled before that rule included; null when no valid answer came.
     */
    public Answer post(Participant participant, String path, byte[] message) {
        String base = participant.deliveryUrl();
        String url = base.endsWith("/") ? base.substring(0, base.length() - 1) + path : base + path;
        if (!properties.deliversTo(url)) {
            log.warn("Participant {} has a delivery address on a host the rail does not deliver to", participant.id());
            return null;
        }
        String signedPath = java.net.URI.create(url).getRawPath();
        Signatures.Signed signed = signatures.request(participant.id(), "POST", signedPath, message);
        try {
            return client.post()
                    .uri(url)
                    .header(HttpHeaders.CONTENT_TYPE, Messages.MEDIA_TYPE)
                    .header(Signatures.PARTICIPANT, signed.participant())
                    .header(Signatures.TIMESTAMP, signed.timestamp())
                    .header(Signatures.SIGNATURE, signed.signature())
                    .body(message)
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        byte[] body = BoundedBody.read(response.getBody(), BoundedBody.MESSAGE);
                        Signatures.Signed answer = new Signatures.Signed(
                                response.getHeaders().getFirst(Signatures.PARTICIPANT),
                                response.getHeaders().getFirst(Signatures.TIMESTAMP),
                                response.getHeaders().getFirst(Signatures.SIGNATURE));
                        if (!participant.id().equals(answer.participant())
                                || !signatures.validAnswer(answer, status, signed.signature(), body)) {
                            log.warn(
                                    "Participant {} answered {} to {} without a valid signature",
                                    participant.id(),
                                    status,
                                    path);
                            return null;
                        }
                        return new Answer(status, body);
                    });
        } catch (RuntimeException unreachable) {
            log.warn("Participant {} did not answer {}: {}", participant.id(), path, unreachable.getMessage());
            return null;
        }
    }
}
