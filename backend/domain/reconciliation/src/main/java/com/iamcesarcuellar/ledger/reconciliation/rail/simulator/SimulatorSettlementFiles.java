package com.iamcesarcuellar.ledger.reconciliation.rail.simulator;

import com.iamcesarcuellar.ledger.common.web.BoundedBody;
import com.iamcesarcuellar.ledger.payments.rail.simulator.RailProperties;
import com.iamcesarcuellar.ledger.payments.rail.simulator.RailSignatures;
import com.iamcesarcuellar.ledger.reconciliation.rail.SettlementFiles;
import io.micrometer.observation.ObservationRegistry;
import java.net.http.HttpClient;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.json.JsonMapper;

/**
 * The adapter of reconciliation to the settlement files of this repository's simulated rail, its only implementation
 * (ADR 90). The rail knows the organization as its participant, and every request and answer is signed with that
 * participant's secret exactly as the rail's other messages are (ADR 42): an answer without a valid signature, an error
 * status or no answer at all is taken as no answer, and the caller tries again later. It never throws for what the
 * network does.
 */
public class SimulatorSettlementFiles implements SettlementFiles {

    private static final Logger log = LoggerFactory.getLogger(SimulatorSettlementFiles.class);

    private record Answer(int status, byte[] body) {}

    private final RestClient client;
    private final RailSignatures signatures;
    private final JsonMapper json;

    public SimulatorSettlementFiles(
            RailProperties properties, RailSignatures signatures, JsonMapper json, ObservationRegistry observations) {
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
        this.json = json;
    }

    @Override
    public List<MailboxEntry> mailbox(String participantId, long after, int limit) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("after", after);
        body.put("limit", limit);
        Answer answer = signed(
                participantId,
                HttpMethod.POST,
                "/rail/v1/statements/mailbox",
                MediaType.APPLICATION_JSON_VALUE,
                json.writeValueAsBytes(body));
        if (answer == null || answer.status() != 200) {
            return null;
        }
        try {
            List<MailboxEntry> entries = new ArrayList<>();
            Object items = json.readValue(answer.body(), Map.class).get("items");
            for (Object item : items instanceof List<?> list ? list : List.of()) {
                if (item instanceof Map<?, ?> entry) {
                    entries.add(new MailboxEntry(
                            ((Number) entry.get("sequence")).longValue(),
                            String.valueOf(entry.get("fileId")),
                            String.valueOf(entry.get("messageId")),
                            String.valueOf(entry.get("sha256")),
                            Instant.parse(String.valueOf(entry.get("publishedAt")))));
                }
            }
            return entries;
        } catch (RuntimeException unreadable) {
            log.warn("The rail's mailbox could not be read: {}", unreadable.getMessage());
            return null;
        }
    }

    @Override
    public byte[] download(String participantId, String fileId) {
        if (fileId == null || !fileId.matches("[0-9a-fA-F-]{36}")) {
            return null;
        }
        Answer answer = signed(
                participantId, HttpMethod.GET, "/rail/v1/statements/{fileId}", Map.of("fileId", fileId), null, null);
        return answer == null || answer.status() != 200 ? null : answer.body();
    }

    @Override
    public Statement read(byte[] content) {
        return Camt053.read(content);
    }

    /**
     * Sends a signed request and returns the answer when it carries a valid signature of the same participant over the
     * request's signature; anything else is null, as if no answer had come.
     */
    private Answer signed(String participantId, HttpMethod method, String path, String contentType, byte[] body) {
        return signed(participantId, method, path, Map.of(), contentType, body);
    }

    /**
     * The address goes as a template and its values, so that the client's measurement names the template and never a
     * file's identifier (ADR 207); the signature covers the address as sent.
     */
    private Answer signed(
            String participantId,
            HttpMethod method,
            String template,
            Map<String, String> values,
            String contentType,
            byte[] body) {
        String path =
                UriComponentsBuilder.fromPath(template).buildAndExpand(values).toUriString();
        byte[] payload = body == null ? new byte[0] : body;
        RailSignatures.Signature signature = signatures.signRequest(participantId, method.name(), path, payload);
        try {
            RestClient.RequestBodySpec request = client.method(method)
                    .uri(template, values)
                    .header(RailSignatures.PARTICIPANT_HEADER, signature.participant())
                    .header(RailSignatures.TIMESTAMP_HEADER, signature.timestamp())
                    .header(RailSignatures.SIGNATURE_HEADER, signature.value());
            if (body != null) {
                request = request.header(HttpHeaders.CONTENT_TYPE, contentType).body(body);
            }
            return request.exchange((sent, response) -> {
                int status = response.getStatusCode().value();
                byte[] answer = BoundedBody.read(response.getBody(), BoundedBody.FILE);
                RailSignatures.Signature returned = new RailSignatures.Signature(
                        response.getHeaders().getFirst(RailSignatures.PARTICIPANT_HEADER),
                        response.getHeaders().getFirst(RailSignatures.TIMESTAMP_HEADER),
                        response.getHeaders().getFirst(RailSignatures.SIGNATURE_HEADER));
                if (!participantId.equals(returned.participant())
                        || !signatures.verifyResponse(returned, status, signature.value(), answer)) {
                    log.warn("The rail's answer {} to {} carries no valid signature; taken as no answer", status, path);
                    return null;
                }
                return new Answer(status, answer);
            });
        } catch (RuntimeException unreachable) {
            log.warn("The rail did not answer {}: {}", path, unreachable.getMessage());
            return null;
        }
    }
}
