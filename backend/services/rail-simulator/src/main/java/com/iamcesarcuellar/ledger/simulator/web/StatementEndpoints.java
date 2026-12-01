package com.iamcesarcuellar.ledger.simulator.web;

import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import com.iamcesarcuellar.ledger.simulator.messages.Messages;
import com.iamcesarcuellar.ledger.simulator.messages.Signatures;
import com.iamcesarcuellar.ledger.simulator.messages.StatementMessages;
import com.iamcesarcuellar.ledger.simulator.rail.Participant;
import com.iamcesarcuellar.ledger.simulator.rail.ParticipantRepository;
import com.iamcesarcuellar.ledger.simulator.rail.RailProblems;
import com.iamcesarcuellar.ledger.simulator.rail.SimulatorMetrics;
import com.iamcesarcuellar.ledger.simulator.settlement.SettlementMetrics;
import com.iamcesarcuellar.ledger.simulator.settlement.SettlementProblems;
import com.iamcesarcuellar.ledger.simulator.settlement.SettlementRepository;
import com.iamcesarcuellar.ledger.simulator.settlement.SettlementRepository.MailboxEntry;
import com.iamcesarcuellar.ledger.simulator.settlement.SettlementRepository.Statement;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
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
 * Where a ledger participant takes its settlement files (ADR 90): its mailbox, read from a cursor, and the download of
 * one file, each request signed with the participant's secret and each answer signed back, as every message between the
 * rail and its participants (ADR 42). A request without a valid, recent signature of a ledger participant is refused
 * with 401 before it is read; a participant only ever sees its own files. The panel does not forward these endpoints.
 */
@RestController
@RequestMapping("/rail/v1/statements")
public class StatementEndpoints {

    private static final int MAX_LIMIT = 200;
    private static final MediaType XML = MediaType.parseMediaType(Messages.MEDIA_TYPE);

    private record Caller(Participant participant, String signature) {}

    /** An entry of the mailbox: its place, and the file it carries with its numbers and its SHA-256. */
    public record MailboxItem(
            long sequence,
            String fileId,
            String type,
            String messageId,
            int statementSequence,
            LocalDate settlementDate,
            String sha256,
            int size,
            Instant publishedAt) {}

    private final ParticipantRepository participants;
    private final SettlementRepository settlements;
    private final Signatures signatures;
    private final SimulatorMetrics metrics;
    private final SettlementMetrics settlementMetrics;
    private final JsonMapper json;

    public StatementEndpoints(
            ParticipantRepository participants,
            SettlementRepository settlements,
            Signatures signatures,
            SimulatorMetrics metrics,
            SettlementMetrics settlementMetrics,
            JsonMapper json) {
        this.participants = participants;
        this.settlements = settlements;
        this.signatures = signatures;
        this.metrics = metrics;
        this.settlementMetrics = settlementMetrics;
        this.json = json;
    }

    /** The participant's mailbox after the cursor {@code after} (0 from the start), oldest first, at most {@code limit}. */
    @PostMapping(path = "/mailbox", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<byte[]> mailbox(HttpServletRequest request, @RequestBody(required = false) byte[] body) {
        Caller caller = verify(request, body);
        long after;
        int limit;
        try {
            Map<?, ?> fields = json.readValue(body, Map.class);
            after = fields.get("after") instanceof Number number ? number.longValue() : 0;
            limit = fields.get("limit") instanceof Number number ? number.intValue() : 50;
        } catch (RuntimeException unreadable) {
            return problem(caller, RailProblems.messageInvalid("The body is not a JSON request of the mailbox."));
        }
        if (after < 0 || limit < 1 || limit > MAX_LIMIT) {
            return problem(
                    caller,
                    RailProblems.messageInvalid("The cursor is 0 or more and the limit from 1 to " + MAX_LIMIT + "."));
        }
        List<MailboxItem> items = new ArrayList<>();
        for (MailboxEntry entry : settlements.mailbox(caller.participant().id(), after, limit)) {
            Statement file = settlements.statement(entry.statementId()).orElseThrow();
            items.add(new MailboxItem(
                    entry.sequence(),
                    file.id().toString(),
                    StatementMessages.CAMT_053,
                    file.messageId(),
                    file.sequence(),
                    file.settlementDate(),
                    HexFormat.of().formatHex(file.sha256()),
                    file.size(),
                    entry.publishedAt()));
        }
        settlementMetrics.mailboxRead(items.isEmpty() ? "empty" : "listed");
        return signed(
                caller, HttpStatus.OK, MediaType.APPLICATION_JSON, json.writeValueAsBytes(Map.of("items", items)));
    }

    /** One of the participant's files, its bytes, the same every time; 404 when it is not one of its files. */
    @GetMapping("/{fileId}")
    public ResponseEntity<byte[]> download(HttpServletRequest request, @PathVariable UUID fileId) {
        Caller caller = verify(request, null);
        Optional<Statement> file = settlements
                .statement(fileId)
                .filter(found ->
                        found.participantId().equals(caller.participant().id()));
        if (file.isEmpty()) {
            return problem(caller, SettlementProblems.fileNotFound());
        }
        settlementMetrics.mailboxRead("downloaded");
        return signed(caller, HttpStatus.OK, XML, settlements.content(fileId).orElseThrow());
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
