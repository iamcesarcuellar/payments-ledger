package com.iamcesarcuellar.ledger.payouts.web;

import com.iamcesarcuellar.ledger.common.idempotency.Idempotency;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyKey;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyScope;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.payouts.PayoutStatus;
import com.iamcesarcuellar.ledger.payouts.internal.DestinationService;
import com.iamcesarcuellar.ledger.payouts.internal.PayoutFilter;
import com.iamcesarcuellar.ledger.payouts.internal.PayoutService;
import com.iamcesarcuellar.ledger.payouts.internal.PayoutService.NewPayout;
import com.iamcesarcuellar.ledger.payouts.internal.PayoutService.PayoutPage;
import com.iamcesarcuellar.ledger.payouts.web.PayoutsRequests.PayoutRequest;
import com.iamcesarcuellar.ledger.payouts.web.PayoutsResponses.BankListResponse;
import com.iamcesarcuellar.ledger.payouts.web.PayoutsResponses.BankResponse;
import com.iamcesarcuellar.ledger.payouts.web.PayoutsResponses.PayoutPageResponse;
import com.iamcesarcuellar.ledger.payouts.web.PayoutsResponses.PayoutResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.time.Instant;
import java.time.format.DateTimeParseException;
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
 * Payouts of the active organization to bank accounts, by batch. Requesting one moves money (it leaves the wallet at
 * once), so it requires an Idempotency-Key; cancelling one is idempotent by nature.
 */
@RestController
@RequestMapping("/api/v1/payouts")
public class PayoutController {

    private static final int MAX_LIMIT = 200;

    private final PayoutService payouts;
    private final DestinationService destinations;
    private final Idempotency idempotency;

    public PayoutController(PayoutService payouts, DestinationService destinations, Idempotency idempotency) {
        this.payouts = payouts;
        this.destinations = destinations;
        this.idempotency = idempotency;
    }

    /** The banks the bank pays to, from its directory: the choices for a destination's bank. */
    @GetMapping("/banks")
    @RequiresPermission(Permission.PAYOUTS_VIEW)
    public BankListResponse banks(ActiveOrganization active) {
        return new BankListResponse(
                destinations.banks(active).stream().map(BankResponse::of).toList());
    }

    /**
     * Newest first, paged by cursor. Filters combine: {@code status}, {@code walletId}, {@code batchId}, and {@code from}
     * (inclusive) and {@code to} (exclusive), instants in ISO 8601 of when the payout was requested.
     */
    @GetMapping
    @RequiresPermission(Permission.PAYOUTS_VIEW)
    public PayoutPageResponse list(
            ActiveOrganization active,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID walletId,
            @RequestParam(required = false) UUID batchId,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "50") int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw CommonProblems.invalidParameter("limit", "The limit must be between 1 and " + MAX_LIMIT + ".");
        }
        Instant start = instant("from", from);
        Instant end = instant("to", to);
        CommonProblems.requirePeriod(start, end);
        PayoutPage page = payouts.list(
                active,
                new PayoutFilter(status(status), walletId, batchId, start, end),
                PayoutCursor.decode(cursor),
                limit);
        return new PayoutPageResponse(
                page.items().stream().map(PayoutResponse::of).toList(), PayoutCursor.encode(page.nextAfter()));
    }

    /** One payout with its timeline: each step with its entry, the bank's reason, and what the bank's files said of it. */
    @GetMapping("/{payoutId}")
    @RequiresPermission(Permission.PAYOUTS_VIEW)
    public PayoutResponse get(ActiveOrganization active, @PathVariable UUID payoutId) {
        return PayoutResponse.of(payouts.get(active, payoutId));
    }

    /**
     * Requests a payout from an active wallet in COP to one of its active destinations, from COP 1,000 to COP
     * 50,000,000 (properties of this product). The money leaves the wallet at once, with one entry into 2300, and waits
     * there for the batch and the bank's answer; the wallet must have the amount available (422 insufficient-funds), and
     * what the release schedule or any other hold sets apart is not available. No fee is charged.
     */
    @PostMapping
    @RequiresPermission(Permission.PAYOUTS_REQUEST)
    public ResponseEntity<PayoutResponse> request(
            ActiveOrganization active,
            @IdempotencyKey.Required IdempotencyKey idempotencyKey,
            @Valid @RequestBody PayoutRequest body) {
        IdempotencyScope scope = IdempotencyScope.organization(active.organizationId());
        return idempotency.execute(idempotencyKey, scope, active.actorId(), () -> {
            PayoutResponse requested = PayoutResponse.of(payouts.request(
                    active,
                    new NewPayout(body.walletId(), body.destinationId(), body.amount()),
                    idempotencyKey.value()));
            return ResponseEntity.created(URI.create("/api/v1/payouts/" + requested.id()))
                    .body(requested);
        });
    }

    /**
     * Cancels a payout no batch has taken yet: its money goes back to the wallet (or to 2700, when the wallet was closed
     * meanwhile) with one entry. A cancelled payout answers as it is; one in a batch or later is 409
     * payout-not-cancellable.
     */
    @PostMapping("/{payoutId}/cancel")
    @RequiresPermission(Permission.PAYOUTS_REQUEST)
    public PayoutResponse cancel(ActiveOrganization active, @PathVariable UUID payoutId) {
        return PayoutResponse.of(payouts.cancel(active, payoutId));
    }

    private static PayoutStatus status(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return PayoutStatus.fromCode(value.strip());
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
