package com.iamcesarcuellar.ledger.simulator.web;

import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import com.iamcesarcuellar.ledger.simulator.bank.BankDesk;
import com.iamcesarcuellar.ledger.simulator.bank.BankMessages;
import com.iamcesarcuellar.ledger.simulator.bank.BankMetrics;
import com.iamcesarcuellar.ledger.simulator.bank.BankProblems;
import com.iamcesarcuellar.ledger.simulator.bank.BankRepository;
import com.iamcesarcuellar.ledger.simulator.messages.Signatures;
import com.iamcesarcuellar.ledger.simulator.rail.Participant;
import com.iamcesarcuellar.ledger.simulator.rail.ParticipantRepository;
import com.iamcesarcuellar.ledger.simulator.rail.RailProblems;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

/**
 * Where the ledger's participants talk to the simulated bank, each request signed with the participant's secret of the
 * simulator and each answer signed back, exactly as the rail's messages (ADR 42, 67): the directory of destination
 * banks, the upload of a batch file (pain.001), the outbox of published files (reports and notices) read from a cursor,
 * the download of one of them, and the state of a batch. A request without a valid, recent signature of a ledger
 * participant is refused with 401 before it is read. The simulator's own API does not reach here, and the panel does
 * not forward it.
 */
@RestController
@RequestMapping("/bank/v1")
public class BankEndpoints {

    private static final int MAX_LIMIT = 200;
    private static final MediaType XML = MediaType.parseMediaType(BankMessages.MEDIA_TYPE);

    private record Caller(Participant participant, String signature) {}

    /** A file of the outbox, as the client lists it. */
    public record OutboxItem(
            String fileId, long sequence, String type, String messageId, String sha256, int size, Instant createdAt) {}

    private final ParticipantRepository participants;
    private final BankDesk desk;
    private final BankRepository bank;
    private final Signatures signatures;
    private final BankMetrics metrics;
    private final JsonMapper json;

    public BankEndpoints(
            ParticipantRepository participants,
            BankDesk desk,
            BankRepository bank,
            Signatures signatures,
            BankMetrics metrics,
            JsonMapper json) {
        this.participants = participants;
        this.desk = desk;
        this.bank = bank;
        this.signatures = signatures;
        this.metrics = metrics;
        this.json = json;
    }

    /** The banks the simulated bank pays to: fixed and fictitious. */
    @GetMapping("/banks")
    public ResponseEntity<byte[]> banks(HttpServletRequest request) {
        Caller caller = verify(request, null);
        List<Map<String, Object>> items = bank.directory().stream()
                .map(entry -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("code", entry.code());
                    item.put("name", entry.name());
                    return item;
                })
                .toList();
        return signed(
                caller, HttpStatus.OK, MediaType.APPLICATION_JSON, json.writeValueAsBytes(Map.of("items", items)));
    }

    /**
     * Receives a batch file: 201 the first time, 200 with the same receipt for the same message and bytes, 409
     * bank-file-conflict for the same message with other bytes, 400 bank-file-invalid for a file the bank cannot read.
     */
    @PostMapping(path = "/files", consumes = BankMessages.MEDIA_TYPE)
    public ResponseEntity<byte[]> receive(HttpServletRequest request, @RequestBody(required = false) byte[] body) {
        Caller caller = verify(request, body);
        try {
            BankDesk.Receipt receipt = desk.receive(caller.participant().id(), body == null ? new byte[0] : body);
            Map<String, Object> answer = new LinkedHashMap<>();
            answer.put("fileId", receipt.file().id().toString());
            answer.put("messageId", receipt.file().messageId());
            answer.put("type", receipt.file().fileType());
            answer.put("sha256", HexFormat.of().formatHex(receipt.file().sha256()));
            answer.put("businessDate", receipt.businessDate().toString());
            answer.put("transactions", receipt.transactions());
            answer.put("controlSum", receipt.controlSum());
            answer.put("receivedAt", receipt.file().createdAt().toString());
            return signed(
                    caller,
                    receipt.created() ? HttpStatus.CREATED : HttpStatus.OK,
                    MediaType.APPLICATION_JSON,
                    json.writeValueAsBytes(answer));
        } catch (ApiProblem refused) {
            return problem(caller, refused);
        }
    }

    /** The client's outbox after the cursor {@code after} (0 from the start), oldest first, at most {@code limit} files. */
    @PostMapping(path = "/outbox", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<byte[]> outbox(HttpServletRequest request, @RequestBody(required = false) byte[] body) {
        Caller caller = verify(request, body);
        long after;
        int limit;
        try {
            Map<?, ?> fields = json.readValue(body, Map.class);
            after = fields.get("after") instanceof Number number ? number.longValue() : 0;
            limit = fields.get("limit") instanceof Number number ? number.intValue() : 50;
        } catch (RuntimeException unreadable) {
            return problem(caller, RailProblems.messageInvalid("The body is not a JSON request of the outbox."));
        }
        if (after < 0 || limit < 1 || limit > MAX_LIMIT) {
            return problem(
                    caller,
                    RailProblems.messageInvalid("The cursor is 0 or more and the limit from 1 to " + MAX_LIMIT + "."));
        }
        List<OutboxItem> items = desk.outbox(caller.participant().id(), after, limit).stream()
                .map(file -> new OutboxItem(
                        file.id().toString(),
                        file.sequence(),
                        file.fileType(),
                        file.messageId(),
                        HexFormat.of().formatHex(file.sha256()),
                        file.size(),
                        file.createdAt()))
                .toList();
        return signed(
                caller, HttpStatus.OK, MediaType.APPLICATION_JSON, json.writeValueAsBytes(Map.of("items", items)));
    }

    /** One published file of the client's outbox, its bytes; 404 when it is not one. */
    @GetMapping("/outbox/{fileId}")
    public ResponseEntity<byte[]> download(HttpServletRequest request, @PathVariable UUID fileId) {
        Caller caller = verify(request, null);
        Optional<byte[]> content = desk.download(caller.participant().id(), fileId);
        if (content.isEmpty()) {
            return problem(caller, BankProblems.fileNotFound());
        }
        return signed(caller, HttpStatus.OK, XML, content.get());
    }

    /**
     * How one of the client's batches stands, by its message identifier: received, or processed with its report
     * published or not yet. A report the bank held back is published now ({@code recovered}). 404 when the bank never
     * received that batch.
     */
    @PostMapping(path = "/batch-status", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<byte[]> batchStatus(HttpServletRequest request, @RequestBody(required = false) byte[] body) {
        Caller caller = verify(request, body);
        String messageId;
        try {
            Object value = json.readValue(body, Map.class).get("messageId");
            messageId = value instanceof String text && !text.isBlank() ? text.strip() : null;
        } catch (RuntimeException unreadable) {
            messageId = null;
        }
        if (messageId == null) {
            return problem(
                    caller,
                    RailProblems.messageInvalid("A batch status request names the batch's message identifier."));
        }
        Optional<BankDesk.BatchState> state =
                desk.batchState(caller.participant().id(), messageId);
        if (state.isEmpty()) {
            return problem(caller, BankProblems.batchNotFound());
        }
        BankDesk.BatchState found = state.get();
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("messageId", found.messageId());
        answer.put("status", found.status());
        answer.put("businessDate", text(found.businessDate()));
        answer.put("processedOn", text(found.processedOn()));
        answer.put("reportPublished", found.reportPublished());
        answer.put("recovered", found.recovered());
        return signed(caller, HttpStatus.OK, MediaType.APPLICATION_JSON, json.writeValueAsBytes(answer));
    }

    private static String text(LocalDate date) {
        return date == null ? null : date.toString();
    }

    private Caller verify(HttpServletRequest request, byte[] body) {
        Signatures.Signed signed = new Signatures.Signed(
                request.getHeader(Signatures.PARTICIPANT),
                request.getHeader(Signatures.TIMESTAMP),
                request.getHeader(Signatures.SIGNATURE));
        Participant participant = signed.participant() == null
                ? null
                : participants
                        .find(signed.participant())
                        .filter(found -> !found.isExternal())
                        .orElse(null);
        if (participant == null
                || !signatures.validRequest(
                        signed, request.getMethod(), request.getRequestURI(), body == null ? new byte[0] : body)) {
            metrics.messageRefused("signature");
            throw RailProblems.signatureInvalid();
        }
        return new Caller(participant, signed.signature());
    }

    private ResponseEntity<byte[]> signed(Caller caller, HttpStatus status, MediaType type, byte[] body) {
        Signatures.Signed signed =
                signatures.answer(caller.participant().id(), status.value(), caller.signature(), body);
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(status)
                .header(Signatures.PARTICIPANT, signed.participant())
                .header(Signatures.TIMESTAMP, signed.timestamp())
                .header(Signatures.SIGNATURE, signed.signature());
        if (type != null) {
            builder.contentType(type);
        }
        return body.length == 0 ? builder.build() : builder.body(body);
    }

    private ResponseEntity<byte[]> problem(Caller caller, ApiProblem refused) {
        metrics.messageRefused(refused.slug());
        ProblemDetail detail = refused.getBody();
        Map<String, Object> members = new LinkedHashMap<>();
        members.put("type", detail.getType() == null ? null : detail.getType().toString());
        members.put("title", detail.getTitle());
        members.put("status", detail.getStatus());
        members.put("detail", detail.getDetail());
        if (detail.getProperties() != null) {
            members.putAll(detail.getProperties());
        }
        return signed(
                caller,
                HttpStatus.valueOf(detail.getStatus()),
                MediaType.APPLICATION_PROBLEM_JSON,
                json.writeValueAsBytes(members));
    }
}
