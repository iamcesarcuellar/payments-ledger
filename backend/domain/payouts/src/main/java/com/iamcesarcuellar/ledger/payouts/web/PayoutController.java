package com.iamcesarcuellar.ledger.payouts.web;

import com.iamcesarcuellar.ledger.common.idempotency.Idempotency;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyKey;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyScope;
import com.iamcesarcuellar.ledger.common.problem.ApiProblems;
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
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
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
    @Operation(
            summary = "Lists the banks the simulated bank pays to",
            description = "Reads the simulated bank's directory of banks: the codes a destination's bank may have,"
                    + " each with its name. An organization that is not yet a participant of the simulated"
                    + " instant-payment rail is enrolled first: the simulated bank knows an organization by its"
                    + " participant.")
    @ApiProblems({"rail-unavailable", "bank-unavailable"})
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
    @Operation(
            summary = "Lists the organization's payouts",
            description = "Reads the organization's payouts, each with its wallet, its destination, its batch and"
                    + " its steps. A payout in a list carries no answers of the simulated bank: read it on its own"
                    + " for `bankAnswers` and `waitingReturn`.")
    @ApiProblems({})
    @GetMapping
    @RequiresPermission(Permission.PAYOUTS_VIEW)
    public PayoutPageResponse list(
            ActiveOrganization active,
            @Parameter(
                            description = "Only the payouts in this status. `requested`: waiting for a batch;"
                                    + " `cancelled`: cancelled before any batch; `batched`: in a batch whose file the simulated"
                                    + " bank has not acknowledged; `sent`: in a batch whose file the simulated bank acknowledged;"
                                    + " `paid`: paid by the simulated bank; `rejected`: rejected by the simulated bank;"
                                    + " `returned`: returned by the simulated bank after it paid it.",
                            schema =
                                    @Schema(
                                            type = "string",
                                            allowableValues = {
                                                "requested",
                                                "cancelled",
                                                "batched",
                                                "sent",
                                                "paid",
                                                "rejected",
                                                "returned"
                                            }))
                    @RequestParam(required = false)
                    String status,
            @Parameter(
                            description = "Only the payouts from this wallet; a wallet the organization does not have"
                                    + " matches none.")
                    @RequestParam(required = false)
                    UUID walletId,
            @Parameter(
                            description = "Only the payouts in this batch; a batch the organization does not have"
                                    + " matches none.")
                    @RequestParam(required = false)
                    UUID batchId,
            @Parameter(
                            description = "The start of the period, included, on `requestedAt`: an ISO 8601 instant, as"
                                    + " in 2026-03-01T05:00:00Z.")
                    @RequestParam(required = false)
                    String from,
            @Parameter(
                            description =
                                    "The end of the period, excluded, on `requestedAt`: an ISO 8601 instant, after"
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
        PayoutPage page = payouts.list(
                active,
                new PayoutFilter(status(status), walletId, batchId, start, end),
                PayoutCursor.decode(cursor),
                limit);
        return new PayoutPageResponse(
                page.items().stream().map(PayoutResponse::of).toList(), PayoutCursor.encode(page.nextAfter()));
    }

    /** One payout with its timeline: each step with its entry, the bank's reason, and what the bank's files said of it. */
    @Operation(
            summary = "Reads a payout with its timeline",
            description = "Reads one payout of the organization with its wallet, its destination and its steps,"
                    + " every answer the simulated bank's files gave about it, and the return that waits for its"
                    + " payment, if one does.")
    @ApiProblems({"payout-not-found"})
    @GetMapping("/{payoutId}")
    @RequiresPermission(Permission.PAYOUTS_VIEW)
    public PayoutResponse get(
            ActiveOrganization active,
            @Parameter(description = "The payout's identifier.") @PathVariable UUID payoutId) {
        return PayoutResponse.of(payouts.get(active, payoutId));
    }

    /**
     * Requests a payout from an active wallet in COP to one of its active destinations, from COP 1,000 to COP
     * 50,000,000 (properties of this product). The money leaves the wallet at once, with one entry into 2300, and waits
     * there for the batch and the bank's answer; the wallet must have the amount available (422 insufficient-funds), and
     * what the release schedule or any other hold sets apart is not available. No fee is charged.
     */
    @Operation(
            summary = "Requests a payout from a wallet to a bank account",
            description = "Takes the amount out of an active wallet in COP at once, to pay it to one of the wallet's"
                    + " active destinations. One entry of kind `payout_request` moves it from the wallet to payouts"
                    + " in transit (2300), so the wallet must have it available: what a hold sets apart, the release"
                    + " schedule's included, does not count. The payout then waits for a batch and for the simulated"
                    + " bank's answer; no fee is charged. Answers 201 with the requested payout.")
    @ApiProblems({
        "wallet-not-found",
        "payout-destination-not-found",
        "payout-amount-out-of-range",
        "wallet-takes-no-payouts",
        "payout-destination-inactive",
        "account-closed",
        "insufficient-funds",
        "amount-out-of-range"
    })
    @ApiResponse(
            responseCode = "201",
            description = "Created",
            useReturnTypeSchema = true,
            headers = @Header(name = "Location", description = "The path the created resource is read at."))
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
    @Operation(
            summary = "Cancels a payout before a batch takes it",
            description = "Cancels a requested payout that no batch has taken yet. One entry of kind"
                    + " `payout_cancellation` gives the amount back from payouts in transit (2300) to the wallet or,"
                    + " when the wallet was closed, to payouts to return (2700); `creditedTo` says which. A cancelled"
                    + " payout is answered as it is.")
    @ApiProblems({"payout-not-found", "payout-not-cancellable", "account-closed", "amount-out-of-range"})
    @PostMapping("/{payoutId}/cancel")
    @RequiresPermission(Permission.PAYOUTS_REQUEST)
    public PayoutResponse cancel(
            ActiveOrganization active,
            @Parameter(description = "The payout's identifier.") @PathVariable UUID payoutId) {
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
