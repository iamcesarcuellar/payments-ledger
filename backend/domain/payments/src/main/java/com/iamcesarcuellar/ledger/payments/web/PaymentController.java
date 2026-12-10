package com.iamcesarcuellar.ledger.payments.web;

import com.iamcesarcuellar.ledger.common.idempotency.Idempotency;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyKey;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyScope;
import com.iamcesarcuellar.ledger.common.problem.ApiProblems;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.payments.PaymentStatus;
import com.iamcesarcuellar.ledger.payments.internal.PaymentFilter;
import com.iamcesarcuellar.ledger.payments.internal.PaymentQueryService;
import com.iamcesarcuellar.ledger.payments.internal.PaymentQueryService.PaymentPage;
import com.iamcesarcuellar.ledger.payments.internal.PaymentRefundService;
import com.iamcesarcuellar.ledger.payments.internal.PaymentRefundService.PreparedRefund;
import com.iamcesarcuellar.ledger.payments.internal.PaymentReturnService;
import com.iamcesarcuellar.ledger.payments.internal.PaymentReturnService.PreparedReturn;
import com.iamcesarcuellar.ledger.payments.rail.RailAnswer;
import com.iamcesarcuellar.ledger.payments.web.PaymentsRequests.RefundRequest;
import com.iamcesarcuellar.ledger.payments.web.PaymentsRequests.ReturnPaymentRequest;
import com.iamcesarcuellar.ledger.payments.web.PaymentsResponses.PaymentPageResponse;
import com.iamcesarcuellar.ledger.payments.web.PaymentsResponses.PaymentResponse;
import com.iamcesarcuellar.ledger.payments.web.PaymentsResponses.RefundListResponse;
import com.iamcesarcuellar.ledger.payments.web.PaymentsResponses.RefundResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Incoming payments of the active organization, which arrive through the instant-payment rail, their returns and their
 * refunds. Returning and refunding move money, so they require an Idempotency-Key.
 */
@RestController
@RequestMapping("/api/v1/payments")
public class PaymentController {

    private static final int MAX_LIMIT = 200;

    private final PaymentQueryService payments;
    private final PaymentReturnService returns;
    private final PaymentRefundService refunds;
    private final Idempotency idempotency;

    public PaymentController(
            PaymentQueryService payments,
            PaymentReturnService returns,
            PaymentRefundService refunds,
            Idempotency idempotency) {
        this.payments = payments;
        this.returns = returns;
        this.refunds = refunds;
        this.idempotency = idempotency;
    }

    /**
     * Newest first, paged by cursor. Filters combine: {@code status}, {@code walletId}, and {@code from}
     * (inclusive) and {@code to} (exclusive), instants in ISO 8601 of when the ledger received the payment.
     */
    @Operation(
            summary = "Lists the organization's incoming payments",
            description = "Reads the incoming payments the simulated instant-payment rail delivered to the"
                    + " organization, rejected ones included, each with its wallet, its charges, its latest return and"
                    + " what its refunds add up to.")
    @ApiProblems({})
    @GetMapping
    @RequiresPermission(Permission.PAYMENTS_VIEW)
    public PaymentPageResponse list(
            ActiveOrganization active,
            @Parameter(
                            description = "Only the payments in this status. `received`: matches none, as a payment is"
                                    + " decided as it arrives; `accepted`: waiting for the rail; `rejected`: refused by the ledger;"
                                    + " `completed`: credited to the wallet; `unapplied`: settled into account 2600; `failed`: not"
                                    + " settled by the rail; `returned`: given back to the payer.",
                            schema =
                                    @Schema(
                                            type = "string",
                                            allowableValues = {
                                                "received",
                                                "accepted",
                                                "rejected",
                                                "completed",
                                                "unapplied",
                                                "failed",
                                                "returned"
                                            }))
                    @RequestParam(required = false)
                    String status,
            @Parameter(
                            description = "Only the payments to this wallet; a wallet the organization does not have"
                                    + " matches none.")
                    @RequestParam(required = false)
                    UUID walletId,
            @Parameter(
                            description =
                                    "The start of the period, included, on `receivedAt`: an ISO 8601 instant, as in"
                                            + " 2026-03-01T05:00:00Z.")
                    @RequestParam(required = false)
                    String from,
            @Parameter(
                            description = "The end of the period, excluded, on `receivedAt`: an ISO 8601 instant, after"
                                    + " `from` when both are given.")
                    @RequestParam(required = false)
                    String to,
            @Parameter(description = "The `nextCursor` of the previous page; left out for the first page.")
                    @RequestParam(required = false)
                    String cursor,
            @Parameter(description = "The page size, from 1 to 200; 50 when left out.")
                    @RequestParam(defaultValue = "50")
                    int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw CommonProblems.invalidParameter("limit", "The limit must be between 1 and " + MAX_LIMIT + ".");
        }
        Instant start = instant("from", from);
        Instant end = instant("to", to);
        CommonProblems.requirePeriod(start, end);
        UUID after = cursor == null || cursor.isBlank() ? null : PaymentCursor.decode(cursor);
        PaymentPage page = payments.list(active, new PaymentFilter(status(status), walletId, start, end), after, limit);
        return new PaymentPageResponse(
                page.items().stream().map(PaymentResponse::of).toList(),
                page.nextAfter() == null ? null : PaymentCursor.encode(page.nextAfter()));
    }

    @Operation(
            summary = "Gets an incoming payment",
            description = "Reads one incoming payment of the organization, with its wallet, its charges, its latest"
                    + " return and what its refunds add up to.")
    @ApiProblems({"payment-not-found"})
    @GetMapping("/{paymentId}")
    @RequiresPermission(Permission.PAYMENTS_VIEW)
    public PaymentResponse get(
            ActiveOrganization active,
            @Parameter(description = "The payment's identifier.") @PathVariable UUID paymentId) {
        return PaymentResponse.of(payments.get(active, paymentId));
    }

    /**
     * Returns the payment to its payer through the rail, whole and once, undoing what it was charged. A completed
     * payment's net (what the wallet kept after its charges) is first set apart in the wallet with a hold, after the
     * release schedule lets it go (422 insufficient-available-funds, with nothing sent, when it is no longer
     * available; no hold when the net was zero); the organization gives back what it charged when the rail settles;
     * an unapplied payment's money waits in 2600. The answer is the payment with its return as the rail left it:
     * completed, rejected (the hold released, the charges in place; it may be asked again) or pending (no answer
     * yet: the money stays apart and the worker asks the rail).
     */
    @Operation(
            summary = "Returns an incoming payment to its payer, whole",
            description = "Sends the whole payment back to its payer through the simulated instant-payment rail,"
                    + " once: only a completed or unapplied payment without refunds pending or completed is"
                    + " returned. A completed payment's net is first set apart in the wallet with a hold, in place of"
                    + " the release schedule's hold if one still keeps it apart, and nothing is sent when the net is"
                    + " not available. When the rail settles the return, the hold is captured into the rail's"
                    + " clearing account (1100), or an unapplied payment's money goes there from 2600, the charges"
                    + " are undone and given back from 4100, 2400 and 2500, and the payment becomes returned. When"
                    + " the rail rejects it, the hold is released, the charges stay and the payment may be returned"
                    + " again; without an answer the return stays pending, its money apart, until the ledger asks"
                    + " the rail again. Answers with the payment and its latest return, both as the rail left them.")
    @ApiProblems({
        "payment-not-found",
        "payment-already-returned",
        "payment-return-in-progress",
        "payment-not-returnable",
        "payment-has-refunds",
        "account-takes-no-holds",
        "insufficient-available-funds"
    })
    @PostMapping("/{paymentId}/return")
    @RequiresPermission(Permission.PAYMENTS_RETURN)
    public ResponseEntity<PaymentResponse> returnPayment(
            ActiveOrganization active,
            @Parameter(description = "The payment's identifier.") @PathVariable UUID paymentId,
            @IdempotencyKey.Required IdempotencyKey idempotencyKey,
            @Valid @RequestBody ReturnPaymentRequest body) {
        active.require(Permission.PAYMENTS_RETURN);
        IdempotencyScope scope = IdempotencyScope.organization(active.organizationId());
        Optional<ResponseEntity<PaymentResponse>> replayed =
                idempotency.replay(idempotencyKey, scope, active.actorId());
        if (replayed.isPresent()) {
            return replayed.get();
        }
        PreparedReturn prepared = returns.prepare(active, paymentId, body.reason(), idempotencyKey.value());
        RailAnswer answer = returns.send(prepared);
        return idempotency.execute(idempotencyKey, scope, active.actorId(), () -> {
            returns.resolve(active.organizationId(), prepared.paymentReturn().id(), answer);
            return ResponseEntity.ok(PaymentResponse.of(payments.detail(active.organizationId(), paymentId)));
        });
    }

    /** The payment's refunds, oldest first, each with its status, reason and entry. */
    @Operation(
            summary = "Lists the refunds of a payment",
            description = "Reads every refund of one of the organization's incoming payments, whatever its status.")
    @ApiProblems({"payment-not-found"})
    @GetMapping("/{paymentId}/refunds")
    @RequiresPermission(Permission.PAYMENTS_VIEW)
    public RefundListResponse refunds(
            ActiveOrganization active,
            @Parameter(description = "The payment's identifier.") @PathVariable UUID paymentId) {
        return new RefundListResponse(
                refunds.list(active, paymentId).stream().map(RefundResponse::of).toList());
    }

    /** One refund of the payment. */
    @Operation(
            summary = "Gets one refund of a payment",
            description = "Reads one refund of one of the organization's incoming payments.")
    @ApiProblems({"payment-not-found", "refund-not-found"})
    @GetMapping("/{paymentId}/refunds/{refundId}")
    @RequiresPermission(Permission.PAYMENTS_VIEW)
    public RefundResponse refund(
            ActiveOrganization active,
            @Parameter(description = "The payment's identifier.") @PathVariable UUID paymentId,
            @Parameter(description = "The refund's identifier.") @PathVariable UUID refundId) {
        active.require(Permission.PAYMENTS_VIEW);
        return RefundResponse.of(refunds.detail(active.organizationId(), paymentId, refundId));
    }

    /**
     * Refunds part or all of a completed payment to its payer through the rail. The amount is first set apart in the
     * wallet with a hold that comes from the refund (422 insufficient-available-funds, with nothing sent, when the wallet
     * does not have it available: money the release schedule keeps apart does not count); the payment's charges stay. The
     * refunds pending and completed of a payment never add up to more than its amount (409 refund-exceeds-payment). The
     * answer is the refund as the rail left it: completed (the hold captured into 1100), rejected (the hold released) or
     * pending (no answer yet: the worker asks the rail).
     */
    @Operation(
            summary = "Refunds part or all of a payment to its payer",
            description = "Sends part or all of a completed payment back to its payer through the simulated"
                    + " instant-payment rail; a payment may have several refunds, and its charges stay as they"
                    + " were. The amount is first set apart in the wallet with a hold, from what is available:"
                    + " money the release schedule keeps apart does not count, and nothing is sent when the amount"
                    + " is not there. A payment returned whole, or with a return waiting for the rail, is not"
                    + " refunded, and its refunds pending and completed never add up to more than its amount. When"
                    + " the rail settles the refund, the hold is captured into the rail's clearing account (1100);"
                    + " when it rejects it, the hold is released; without an answer the refund stays pending until"
                    + " the ledger asks the rail again. Answers 201 with the refund as the rail left it.")
    @ApiProblems({
        "payment-not-found",
        "payment-not-refundable",
        "refund-exceeds-payment",
        "account-takes-no-holds",
        "insufficient-available-funds"
    })
    @ApiResponse(
            responseCode = "201",
            description = "Created",
            useReturnTypeSchema = true,
            headers = @Header(name = "Location", description = "The path the created resource is read at."))
    @PostMapping("/{paymentId}/refunds")
    @RequiresPermission(Permission.PAYMENTS_REFUND)
    public ResponseEntity<RefundResponse> refundPayment(
            ActiveOrganization active,
            @Parameter(description = "The payment's identifier.") @PathVariable UUID paymentId,
            @IdempotencyKey.Required IdempotencyKey idempotencyKey,
            @Valid @RequestBody RefundRequest body) {
        active.require(Permission.PAYMENTS_REFUND);
        IdempotencyScope scope = IdempotencyScope.organization(active.organizationId());
        Optional<ResponseEntity<RefundResponse>> replayed = idempotency.replay(idempotencyKey, scope, active.actorId());
        if (replayed.isPresent()) {
            return replayed.get();
        }
        PreparedRefund prepared =
                refunds.prepare(active, paymentId, body.amount(), body.reason(), idempotencyKey.value());
        RailAnswer answer = refunds.send(prepared);
        return idempotency.execute(idempotencyKey, scope, active.actorId(), () -> {
            refunds.resolve(active.organizationId(), prepared.refund().id(), answer);
            RefundResponse refund = RefundResponse.of(refunds.detail(
                    active.organizationId(), paymentId, prepared.refund().id()));
            return ResponseEntity.created(URI.create("/api/v1/payments/" + paymentId + "/refunds/" + refund.id()))
                    .body(refund);
        });
    }

    private static PaymentStatus status(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return PaymentStatus.fromCode(value.strip());
        } catch (IllegalArgumentException unknown) {
            throw CommonProblems.invalidParameter("status", "The value of status is not one of the documented codes.");
        }
    }

    private static Instant instant(String parameter, String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return Instant.parse(value.strip());
        } catch (DateTimeParseException malformed) {
            throw CommonProblems.invalidParameter(
                    parameter, "The value of " + parameter + " is not an ISO 8601 instant.");
        }
    }
}
