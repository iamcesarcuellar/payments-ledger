package com.iamcesarcuellar.ledger.payments.web;

import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import com.iamcesarcuellar.ledger.common.problem.ApiProblems;
import com.iamcesarcuellar.ledger.payments.PaymentsProblems;
import com.iamcesarcuellar.ledger.payments.StatusReason;
import com.iamcesarcuellar.ledger.payments.internal.IncomingPaymentService;
import com.iamcesarcuellar.ledger.payments.internal.IncomingPaymentService.Decision;
import com.iamcesarcuellar.ledger.payments.internal.ParticipantService;
import com.iamcesarcuellar.ledger.payments.internal.PaymentsMetrics;
import com.iamcesarcuellar.ledger.payments.rail.IncomingOrder;
import com.iamcesarcuellar.ledger.payments.rail.RailAnswer;
import com.iamcesarcuellar.ledger.payments.rail.SettlementNotice;
import com.iamcesarcuellar.ledger.payments.rail.simulator.RailMessages;
import com.iamcesarcuellar.ledger.payments.rail.simulator.RailSignatures;
import com.iamcesarcuellar.ledger.payments.rail.simulator.RailSignatures.Signature;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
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
 * Where the simulated rail delivers messages for the ledger's participants: the transfers it delivers
 * (pacs.008) and its settlement notices (pacs.002). Apart from the API of the panel: no session counts here,
 * only the participant's signature (ADR 42), and every answer is signed in turn. A message without a valid,
 * recent signature of one of the ledger's participants is refused with 401 before it is read.
 */
@RestController
@RequestMapping("/rail/v1")
public class RailEndpoints {

    private static final MediaType XML = MediaType.parseMediaType(RailMessages.MEDIA_TYPE);
    private static final MediaType PROBLEM = MediaType.APPLICATION_PROBLEM_JSON;

    private record Verified(UUID organizationId, String participantId, String signature) {}

    private final IncomingPaymentService incoming;
    private final ParticipantService participants;
    private final RailSignatures signatures;
    private final PaymentsMetrics metrics;
    private final JsonMapper json;
    private final Clock clock;

    public RailEndpoints(
            IncomingPaymentService incoming,
            ParticipantService participants,
            RailSignatures signatures,
            PaymentsMetrics metrics,
            JsonMapper json,
            Clock clock) {
        this.incoming = incoming;
        this.participants = participants;
        this.signatures = signatures;
        this.metrics = metrics;
        this.json = json;
        this.clock = clock;
    }

    /** A transfer for one of the ledger's participants: answered at once with a pacs.002, accepted or rejected. */
    @Operation(
            summary = "Receives and decides a transfer that the simulated rail delivers",
            description = "Takes a pacs.008.001.08 of one transaction in application/xml, with its message and"
                    + " transaction identifiers and its amount, whose creditor agent is the participant the"
                    + " message is for. The ledger decides it at once and moves no money: rejected with AM03 when"
                    + " the currency is not COP, AM02 when the amount cannot be read, is not positive or is over the"
                    + " limit of an instant payment, AC03 when the key is not an active key of the organization's"
                    + " wallets or the creditor account is not that wallet's, AC04 when the wallet is closed, and"
                    + " accepted otherwise. The same transaction again gets the same decision, and its identifier"
                    + " with other content gets AM05; neither changes anything. Answers with a pacs.002.001.10 in"
                    + " application/xml, TxSts ACCP or RJCT with the reason in StsRsnInf/Rsn/Cd, and a refusal with"
                    + " application/problem+json. The money is credited only once the rail reports the transfer"
                    + " settled: in its settlement notice (POST /rail/v1/status-reports) or in its answer when the"
                    + " ledger asks about it.")
    @ApiProblems({"rail-signature-invalid", "rail-message-invalid"})
    @ApiResponse(
            responseCode = "200",
            description = "OK",
            content = @Content(mediaType = RailMessages.MEDIA_TYPE, schema = @Schema(type = "string")))
    @PostMapping(path = "/transfers", consumes = RailMessages.MEDIA_TYPE)
    public ResponseEntity<byte[]> transfer(
            HttpServletRequest request,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                            required = true,
                            content = @Content(mediaType = RailMessages.MEDIA_TYPE, schema = @Schema(type = "string")))
                    @RequestBody(required = false)
                    byte[] body) {
        Verified verified = verify(request, body);
        try {
            RailMessages.Transfer transfer = RailMessages.readTransfer(body);
            if (transfer == null) {
                throw PaymentsProblems.railMessageInvalid("The body is not a pacs.008.001.08 of one transaction.");
            }
            if (!verified.participantId().equals(transfer.creditorAgent())) {
                throw PaymentsProblems.railMessageInvalid("The transfer is addressed to another participant.");
            }
            Decision decision = incoming.receive(new IncomingOrder(
                    verified.organizationId(),
                    verified.participantId(),
                    transfer.transactionId(),
                    transfer.messageId(),
                    transfer.endToEndId(),
                    transfer.acceptedAt(),
                    RailMessages.minorUnits(transfer.amount()),
                    transfer.currency(),
                    transfer.keyType(),
                    transfer.keyValue(),
                    transfer.creditorAccount(),
                    transfer.debtorName(),
                    transfer.debtorAccount(),
                    transfer.debtorAgent(),
                    transfer.reference(),
                    transfer.fingerprint()));
            byte[] answer = RailMessages.transferAnswer(
                    Ids.newId().toString().replace("-", ""),
                    clock.instant(),
                    transfer,
                    decision.accepted(),
                    decision.reason() == null ? null : decision.reason().code());
            return signed(verified, HttpStatus.OK, XML, answer);
        } catch (ApiProblem refused) {
            return signed(verified, HttpStatus.valueOf(refused.getStatusCode().value()), PROBLEM, problem(refused));
        }
    }

    /** The rail's word on a transfer it delivered: settled (ACSC) or not (RJCT). Answered 204 once applied. */
    @Operation(
            summary = "Applies the simulated rail's settlement notice of a delivered transfer",
            description = "Takes a pacs.002.001.10 in application/xml about one transaction the ledger accepted"
                    + " (OrgnlTxId): TxSts ACSC when the rail settled it, or RJCT with its reason in"
                    + " StsRsnInf/Rsn/Cd when it did not. ACSC records one entry that debits the rail's clearing"
                    + " account (1100) and credits the wallet, takes the merchant's charges from it into 4100, 2400"
                    + " and 2500, and leaves the payment completed, its net held apart while a release schedule"
                    + " keeps it; a closed wallet's money goes to 2600 instead, and the payment is unapplied. RJCT"
                    + " leaves the payment failed with the rail's reason, or MS03 for a code the ledger does not"
                    + " know. A notice that agrees with how the payment already ended changes nothing. Answers 204"
                    + " with no body once applied, and a refusal with application/problem+json.")
    @ApiProblems({"rail-signature-invalid", "rail-message-rejected", "account-closed", "rail-message-invalid"})
    @ApiResponse(responseCode = "204", description = "No content", content = @Content)
    @PostMapping(path = "/status-reports", consumes = RailMessages.MEDIA_TYPE)
    public ResponseEntity<byte[]> statusReport(
            HttpServletRequest request,
            @io.swagger.v3.oas.annotations.parameters.RequestBody(
                            required = true,
                            content = @Content(mediaType = RailMessages.MEDIA_TYPE, schema = @Schema(type = "string")))
                    @RequestBody(required = false)
                    byte[] body) {
        Verified verified = verify(request, body);
        try {
            RailMessages.StatusReport report = RailMessages.readStatusReport(body);
            if (report == null || report.transactionId() == null) {
                throw PaymentsProblems.railMessageInvalid("The body is not a pacs.002.001.10 about one transaction.");
            }
            RailAnswer answer = switch (report.status()) {
                case "ACSC" -> RailAnswer.settled(report.settledAt());
                case "RJCT" -> RailAnswer.rejected(StatusReason.fromCodeOrOther(report.reason()));
                default -> null;
            };
            if (answer == null) {
                throw PaymentsProblems.railMessageInvalid("A settlement notice is ACSC or RJCT.");
            }
            incoming.settle(new SettlementNotice(verified.organizationId(), report.transactionId(), answer));
            return signed(verified, HttpStatus.NO_CONTENT, null, new byte[0]);
        } catch (ApiProblem refused) {
            return signed(verified, HttpStatus.valueOf(refused.getStatusCode().value()), PROBLEM, problem(refused));
        }
    }

    /** The organization of a participant whose signature is valid and recent; 401 for anything else. */
    private Verified verify(HttpServletRequest request, byte[] body) {
        Signature signature = new Signature(
                request.getHeader(RailSignatures.PARTICIPANT_HEADER),
                request.getHeader(RailSignatures.TIMESTAMP_HEADER),
                request.getHeader(RailSignatures.SIGNATURE_HEADER));
        UUID organizationId = signature.participant() == null
                ? null
                : participants.organizationOf(signature.participant()).orElse(null);
        if (organizationId == null
                || !signatures.verifyRequest(
                        signature, request.getMethod(), request.getRequestURI(), body == null ? new byte[0] : body)) {
            metrics.messageRejected("signature");
            throw PaymentsProblems.railSignatureInvalid();
        }
        return new Verified(organizationId, signature.participant(), signature.value());
    }

    private ResponseEntity<byte[]> signed(Verified verified, HttpStatus status, MediaType type, byte[] body) {
        Signature signature =
                signatures.signResponse(verified.participantId(), status.value(), verified.signature(), body);
        ResponseEntity.BodyBuilder builder = ResponseEntity.status(status)
                .header(RailSignatures.PARTICIPANT_HEADER, signature.participant())
                .header(RailSignatures.TIMESTAMP_HEADER, signature.timestamp())
                .header(RailSignatures.SIGNATURE_HEADER, signature.value());
        if (type != null) {
            builder.contentType(type);
        }
        return status == HttpStatus.NO_CONTENT ? builder.build() : builder.body(body);
    }

    private byte[] problem(ApiProblem refused) {
        ProblemDetail detail = refused.getBody();
        Map<String, Object> members = new LinkedHashMap<>();
        URI type = detail.getType();
        members.put("type", type == null ? null : type.toString());
        members.put("title", detail.getTitle());
        members.put("status", detail.getStatus());
        members.put("detail", detail.getDetail());
        if (detail.getProperties() != null) {
            members.putAll(detail.getProperties());
        }
        return json.writeValueAsBytes(members);
    }
}
