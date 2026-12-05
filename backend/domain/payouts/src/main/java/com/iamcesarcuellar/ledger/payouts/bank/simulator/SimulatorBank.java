package com.iamcesarcuellar.ledger.payouts.bank.simulator;

import com.iamcesarcuellar.ledger.common.web.BoundedBody;
import com.iamcesarcuellar.ledger.payments.rail.simulator.RailSignatures;
import com.iamcesarcuellar.ledger.payouts.bank.PayoutBank;
import io.micrometer.observation.ObservationRegistry;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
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
 * The adapter of the payouts' bank to the bank of this repository's simulator, its only implementation (ADR 67). The
 * bank knows the organization as the participant it is in the simulator, and every request and answer is signed with
 * that participant's secret exactly as the rail's messages are (ADR 42): an answer without a valid signature, an error
 * status or no answer at all is taken as no answer, and the worker tries again later. It never throws for what the
 * network does. The directory of destination banks, which the bank keeps fixed, is kept here for a while.
 */
public class SimulatorBank implements PayoutBank {

    private static final Logger log = LoggerFactory.getLogger(SimulatorBank.class);

    private record Answer(int status, byte[] body) {}

    private record Directory(List<DestinationBank> banks, Instant until) {}

    private final RestClient client;
    private final RailSignatures signatures;
    private final BankProperties properties;
    private final JsonMapper json;
    private final Clock clock;
    private final Map<String, Directory> directories = new ConcurrentHashMap<>();

    public SimulatorBank(
            BankProperties properties,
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
    public List<DestinationBank> directory(String participantId) {
        Directory known = directories.get(participantId);
        if (known != null && clock.instant().isBefore(known.until())) {
            return known.banks();
        }
        Answer answer = signed(participantId, HttpMethod.GET, "/bank/v1/banks", null, null);
        if (answer == null || answer.status() != 200) {
            return List.of();
        }
        try {
            List<DestinationBank> banks = new ArrayList<>();
            for (Object item : items(json.readValue(answer.body(), Map.class))) {
                if (item instanceof Map<?, ?> bank
                        && bank.get("code") instanceof String code
                        && bank.get("name") instanceof String name) {
                    banks.add(new DestinationBank(code, name));
                }
            }
            List<DestinationBank> fixed = List.copyOf(banks);
            directories.put(participantId, new Directory(fixed, clock.instant().plus(properties.directoryTtl())));
            return fixed;
        } catch (RuntimeException unreadable) {
            log.warn("The bank's directory could not be read: {}", unreadable.getMessage());
            return List.of();
        }
    }

    @Override
    public BatchFile batchFile(BatchToPay batch) {
        return BankFiles.batch(batch);
    }

    @Override
    public Upload upload(String participantId, BatchFile file) {
        Answer answer = signed(participantId, HttpMethod.POST, "/bank/v1/files", BankFiles.MEDIA_TYPE, file.content());
        if (answer == null) {
            return new Upload(Upload.Result.NO_ANSWER, null, "no answer");
        }
        try {
            if (answer.status() == 200 || answer.status() == 201) {
                Object fileId = json.readValue(answer.body(), Map.class).get("fileId");
                return fileId == null
                        ? new Upload(Upload.Result.NO_ANSWER, null, "an acknowledgement without a file")
                        : new Upload(Upload.Result.ACKNOWLEDGED, fileId.toString(), null);
            }
            if (answer.status() == 400 || answer.status() == 409) {
                Object detail = answer.body().length == 0
                        ? null
                        : json.readValue(answer.body(), Map.class).get("detail");
                return new Upload(
                        Upload.Result.REFUSED,
                        null,
                        detail == null ? "refused with " + answer.status() : detail.toString());
            }
        } catch (RuntimeException unreadable) {
            log.warn(
                    "The bank's answer to the file {} could not be read: {}",
                    file.messageId(),
                    unreadable.getMessage());
        }
        return new Upload(Upload.Result.NO_ANSWER, null, "answered " + answer.status());
    }

    @Override
    public List<PublishedFile> outbox(String participantId, long after, int limit) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("after", after);
        body.put("limit", limit);
        Answer answer = signed(
                participantId,
                HttpMethod.POST,
                "/bank/v1/outbox",
                MediaType.APPLICATION_JSON_VALUE,
                json.writeValueAsBytes(body));
        if (answer == null || answer.status() != 200) {
            return null;
        }
        try {
            List<PublishedFile> files = new ArrayList<>();
            for (Object item : items(json.readValue(answer.body(), Map.class))) {
                if (item instanceof Map<?, ?> file) {
                    files.add(new PublishedFile(
                            String.valueOf(file.get("fileId")),
                            ((Number) file.get("sequence")).longValue(),
                            String.valueOf(file.get("type")),
                            String.valueOf(file.get("messageId")),
                            String.valueOf(file.get("sha256")),
                            Instant.parse(String.valueOf(file.get("createdAt")))));
                }
            }
            return files;
        } catch (RuntimeException unreadable) {
            log.warn("The bank's outbox could not be read: {}", unreadable.getMessage());
            return null;
        }
    }

    @Override
    public byte[] download(String participantId, String fileId) {
        if (fileId == null || !fileId.matches("[0-9a-fA-F-]{36}")) {
            return null;
        }
        Answer answer =
                signed(participantId, HttpMethod.GET, "/bank/v1/outbox/{fileId}", Map.of("fileId", fileId), null, null);
        return answer == null || answer.status() != 200 ? null : answer.body();
    }

    @Override
    public BankAnswers read(String fileType, byte[] content) {
        return BankFiles.read(fileType, content);
    }

    @Override
    public BatchState batchState(String participantId, String messageId) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("messageId", messageId);
        Answer answer = signed(
                participantId,
                HttpMethod.POST,
                "/bank/v1/batch-status",
                MediaType.APPLICATION_JSON_VALUE,
                json.writeValueAsBytes(body));
        if (answer == null) {
            return new BatchState(BatchState.State.NO_ANSWER, false);
        }
        if (answer.status() == 404) {
            return new BatchState(BatchState.State.UNKNOWN, false);
        }
        if (answer.status() != 200) {
            return new BatchState(BatchState.State.NO_ANSWER, false);
        }
        try {
            Map<?, ?> state = json.readValue(answer.body(), Map.class);
            boolean answered = Boolean.TRUE.equals(state.get("reportPublished"));
            return new BatchState(
                    answered ? BatchState.State.ANSWERED : BatchState.State.PENDING,
                    Boolean.TRUE.equals(state.get("recovered")));
        } catch (RuntimeException unreadable) {
            return new BatchState(BatchState.State.NO_ANSWER, false);
        }
    }

    private static List<?> items(Map<?, ?> body) {
        return body.get("items") instanceof List<?> list ? list : List.of();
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
                    log.warn("The bank's answer {} to {} carries no valid signature; taken as no answer", status, path);
                    return null;
                }
                return new Answer(status, answer);
            });
        } catch (RuntimeException unreachable) {
            log.warn("The bank did not answer {}: {}", path, unreachable.getMessage());
            return null;
        }
    }
}
