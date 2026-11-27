package com.iamcesarcuellar.ledger.payments.web;

import com.iamcesarcuellar.ledger.common.idempotency.Idempotency;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyKey;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyScope;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.payments.PaymentStatus;
import com.iamcesarcuellar.ledger.payments.internal.PaymentFilter;
import com.iamcesarcuellar.ledger.payments.internal.PaymentQueryService;
import com.iamcesarcuellar.ledger.payments.internal.PaymentQueryService.PaymentPage;
import com.iamcesarcuellar.ledger.payments.internal.PaymentReturnService;
import com.iamcesarcuellar.ledger.payments.internal.PaymentReturnService.PreparedReturn;
import com.iamcesarcuellar.ledger.payments.rail.RailAnswer;
import com.iamcesarcuellar.ledger.payments.web.PaymentsRequests.ReturnPaymentRequest;
import com.iamcesarcuellar.ledger.payments.web.PaymentsResponses.PaymentPageResponse;
import com.iamcesarcuellar.ledger.payments.web.PaymentsResponses.PaymentResponse;
import jakarta.validation.Valid;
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
 * Incoming payments of the active organization, which arrive through the instant-payment rail, and their returns.
 * Returning moves money, so it requires an Idempotency-Key.
 */
@RestController
@RequestMapping("/api/v1/payments")
public class PaymentController {

    private static final int MAX_LIMIT = 200;

    private final PaymentQueryService payments;
    private final PaymentReturnService returns;
    private final Idempotency idempotency;

    public PaymentController(PaymentQueryService payments, PaymentReturnService returns, Idempotency idempotency) {
        this.payments = payments;
        this.returns = returns;
        this.idempotency = idempotency;
    }

    /**
     * Newest first, paged by cursor. Filters combine: {@code status}, {@code walletId}, and {@code from}
     * (inclusive) and {@code to} (exclusive), instants in ISO 8601 of when the ledger received the payment.
     */
    @GetMapping
    public PaymentPageResponse list(ActiveOrganization active,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID walletId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "50") int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw CommonProblems.invalidParameter("limit", "The limit must be between 1 and " + MAX_LIMIT + ".");
        }
        UUID after = cursor == null || cursor.isBlank() ? null : PaymentCursor.decode(cursor);
        PaymentPage page = payments.list(active, new PaymentFilter(status(status), walletId, instant("from", from),
                instant("to", to)), after, limit);
        return new PaymentPageResponse(page.items().stream().map(PaymentResponse::of).toList(),
                page.nextAfter() == null ? null : PaymentCursor.encode(page.nextAfter()));
    }

    @GetMapping("/{paymentId}")
    public PaymentResponse get(ActiveOrganization active, @PathVariable UUID paymentId) {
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
    @PostMapping("/{paymentId}/return")
    public ResponseEntity<PaymentResponse> returnPayment(ActiveOrganization active, @PathVariable UUID paymentId,
            @IdempotencyKey.Required IdempotencyKey idempotencyKey, @Valid @RequestBody ReturnPaymentRequest body) {
        active.require(Permission.PAYMENTS_RETURN);
        IdempotencyScope scope = IdempotencyScope.organization(active.organizationId());
        Optional<ResponseEntity<PaymentResponse>> replayed = idempotency.replay(idempotencyKey, scope, active.userId());
        if (replayed.isPresent()) {
            return replayed.get();
        }
        PreparedReturn prepared = returns.prepare(active, paymentId, body.reason(), idempotencyKey.value());
        RailAnswer answer = returns.send(prepared);
        return idempotency.execute(idempotencyKey, scope, active.userId(), () -> {
            returns.resolve(active.organizationId(), prepared.paymentReturn().id(), answer);
            return ResponseEntity.ok(PaymentResponse.of(payments.detail(active.organizationId(), paymentId)));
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
            throw CommonProblems.invalidParameter(parameter, "The value of " + parameter + " is not an ISO 8601 instant.");
        }
    }
}
