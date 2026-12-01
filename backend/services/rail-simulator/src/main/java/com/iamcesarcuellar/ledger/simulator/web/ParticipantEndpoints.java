package com.iamcesarcuellar.ledger.simulator.web;

import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import com.iamcesarcuellar.ledger.simulator.messages.Messages;
import com.iamcesarcuellar.ledger.simulator.messages.Signatures;
import com.iamcesarcuellar.ledger.simulator.rail.AppliedFaults;
import com.iamcesarcuellar.ledger.simulator.rail.Fault;
import com.iamcesarcuellar.ledger.simulator.rail.FaultRepository;
import com.iamcesarcuellar.ledger.simulator.rail.Participant;
import com.iamcesarcuellar.ledger.simulator.rail.ParticipantDesk;
import com.iamcesarcuellar.ledger.simulator.rail.ParticipantRepository;
import com.iamcesarcuellar.ledger.simulator.rail.RailProblems;
import com.iamcesarcuellar.ledger.simulator.rail.RailReturn;
import com.iamcesarcuellar.ledger.simulator.rail.SimulatorMetrics;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

/**
 * Where ledger participants talk to the rail, each message signed with the participant's secret and each answer
 * signed back (ADR 42): the key directory (signed JSON), returns (pacs.004) and status queries (pacs.028). A
 * message without a valid, recent signature of an enrolled participant is refused with 401 before it is read.
 */
@RestController
@RequestMapping("/rail/v1")
public class ParticipantEndpoints {

    private static final Logger log = LoggerFactory.getLogger(ParticipantEndpoints.class);
    private static final MediaType XML = MediaType.parseMediaType(Messages.MEDIA_TYPE);

    private record Caller(Participant participant, String signature) {}

    private final ParticipantRepository participants;
    private final ParticipantDesk desk;
    private final FaultRepository faults;
    private final Signatures signatures;
    private final SimulatorMetrics metrics;
    private final JsonMapper json;
    private final Clock clock;

    public ParticipantEndpoints(
            ParticipantRepository participants,
            ParticipantDesk desk,
            FaultRepository faults,
            Signatures signatures,
            SimulatorMetrics metrics,
            JsonMapper json,
            Clock clock) {
        this.participants = participants;
        this.desk = desk;
        this.faults = faults;
        this.signatures = signatures;
        this.metrics = metrics;
        this.json = json;
        this.clock = clock;
    }

    /** Registers a key for one of the participant's accounts: 201 the first time, 200 again, 409 when another account has it. */
    @PostMapping(path = "/keys", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<byte[]> register(HttpServletRequest request, @RequestBody(required = false) byte[] body) {
        Caller caller = verify(request, body);
        try {
            Map<?, ?> fields = json.readValue(body, Map.class);
            String type = text(fields.get("type"));
            String value = text(fields.get("value"));
            String account = text(fields.get("accountReference"));
            String holder = text(fields.get("holderName"));
            boolean merchant = Boolean.TRUE.equals(fields.get("merchant"));
            if (!desk.knownKeyType(type)
                    || value == null
                    || account == null
                    || holder == null
                    || ("merchant_code".equals(type) && !merchant)) {
                throw RailProblems.messageInvalid(
                        "A key registration names a known type, a value, the account and its holder.");
            }
            ParticipantDesk.Registration registration =
                    desk.register(caller.participant(), type, value, account, holder, merchant);
            if (registration == ParticipantDesk.Registration.TAKEN) {
                throw RailProblems.keyTaken();
            }
            return signed(
                    caller,
                    registration == ParticipantDesk.Registration.CREATED ? HttpStatus.CREATED : HttpStatus.OK,
                    MediaType.APPLICATION_JSON,
                    json.writeValueAsBytes(Map.of("status", "active")));
        } catch (ApiProblem refused) {
            return problem(caller, refused);
        } catch (RuntimeException unreadable) {
            return problem(caller, RailProblems.messageInvalid("The body is not a JSON key registration."));
        }
    }

    /** Takes one of the participant's keys out of the directory; a key that is not there is answered as absent. */
    @PostMapping(path = "/keys/cancellations", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<byte[]> cancel(HttpServletRequest request, @RequestBody(required = false) byte[] body) {
        Caller caller = verify(request, body);
        try {
            Map<?, ?> fields = json.readValue(body, Map.class);
            boolean cancelled = desk.cancel(caller.participant(), text(fields.get("type")), text(fields.get("value")));
            return signed(
                    caller,
                    HttpStatus.OK,
                    MediaType.APPLICATION_JSON,
                    json.writeValueAsBytes(Map.of("status", cancelled ? "cancelled" : "absent")));
        } catch (RuntimeException unreadable) {
            return problem(caller, RailProblems.messageInvalid("The body is not a JSON key cancellation."));
        }
    }

    /**
     * A return of a settled transfer the participant received, decided at once and answered with a pacs.002: ACSC
     * when settled, RJCT with its reason otherwise. A return's faults act here: rejected, answered late, or
     * answered never (504 without a message, as a lost answer looks).
     */
    @PostMapping(path = "/returns", consumes = Messages.MEDIA_TYPE)
    public ResponseEntity<byte[]> returnTransfer(
            HttpServletRequest request, @RequestBody(required = false) byte[] body) {
        Caller caller = verify(request, body);
        Messages.Return message = Messages.readReturn(body);
        if (message == null) {
            return problem(
                    caller, RailProblems.messageInvalid("The body is not a pacs.004.001.09 of one transaction."));
        }
        AppliedFaults applied = faults.take(Fault.FOR_RETURNS, clock.instant());
        RailReturn decided = desk.returnTransfer(caller.participant(), message, applied);
        if (applied.has(Fault.SLOW_CONFIRMATION)) {
            sleep(Duration.ofSeconds(applied.seconds(Fault.SLOW_CONFIRMATION)));
        }
        if (applied.has(Fault.DROP_CONFIRMATION)) {
            log.info("Return {} decided {}; its answer is dropped by a fault", message.messageId(), decided.status());
            return ResponseEntity.status(HttpStatus.GATEWAY_TIMEOUT).build();
        }
        boolean settled = "settled".equals(decided.status());
        byte[] answer = Messages.status(
                messageId(),
                clock.instant(),
                message.messageId(),
                Messages.PACS_004,
                message.endToEndId(),
                message.originalTransactionId(),
                settled ? "ACSC" : "RJCT",
                settled ? null : decided.rejectionReason(),
                settled ? decided.receivedAt() : null);
        return signed(caller, HttpStatus.OK, XML, answer);
    }

    /** How one of the participant's operations stands, as a pacs.002; 404 when the rail has no such operation of it. */
    @PostMapping(path = "/status-requests", consumes = Messages.MEDIA_TYPE)
    public ResponseEntity<byte[]> status(HttpServletRequest request, @RequestBody(required = false) byte[] body) {
        Caller caller = verify(request, body);
        Messages.StatusQuery query = Messages.readStatusQuery(body);
        if (query == null) {
            return problem(caller, RailProblems.messageInvalid("The body is not a pacs.028.001.03 about one message."));
        }
        Optional<ParticipantDesk.Answer> answer = desk.status(caller.participant(), query);
        if (answer.isEmpty()) {
            return signed(caller, HttpStatus.NOT_FOUND, null, new byte[0]);
        }
        ParticipantDesk.Answer found = answer.get();
        return signed(
                caller,
                HttpStatus.OK,
                XML,
                Messages.status(
                        messageId(),
                        clock.instant(),
                        found.originalMessageId(),
                        found.originalMessageName(),
                        found.endToEndId(),
                        found.transactionId(),
                        found.status(),
                        "RJCT".equals(found.status()) ? found.reason() : null,
                        found.settledAt()));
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

    private static String text(Object value) {
        return value instanceof String text && !text.isBlank() ? text.strip() : null;
    }

    private static String messageId() {
        return com.iamcesarcuellar.ledger.common.ids.Ids.newId().toString().replace("-", "");
    }

    private static void sleep(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
