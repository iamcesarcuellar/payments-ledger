package com.iamcesarcuellar.ledger.payouts.web;

import com.iamcesarcuellar.ledger.common.idempotency.Idempotency;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyKey;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyScope;
import com.iamcesarcuellar.ledger.common.problem.ApiProblems;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.payouts.internal.DestinationService;
import com.iamcesarcuellar.ledger.payouts.internal.DestinationService.NewDestination;
import com.iamcesarcuellar.ledger.payouts.web.PayoutsRequests.DestinationRequest;
import com.iamcesarcuellar.ledger.payouts.web.PayoutsResponses.DestinationListResponse;
import com.iamcesarcuellar.ledger.payouts.web.PayoutsResponses.DestinationResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The bank accounts a wallet is paid out to. They are added (with an optional Idempotency-Key), listed and deactivated,
 * never edited or deleted; each copies the wallet holder's name and identity document.
 */
@RestController
@RequestMapping("/api/v1/wallets/{walletId}/payout-destinations")
public class DestinationController {

    private final DestinationService destinations;
    private final Idempotency idempotency;

    public DestinationController(DestinationService destinations, Idempotency idempotency) {
        this.destinations = destinations;
        this.idempotency = idempotency;
    }

    /** The wallet's destinations, newest first, active and deactivated. */
    @Operation(
            summary = "Lists a wallet's payout destinations",
            description =
                    "Reads every bank account the wallet has had as a payout destination, active and" + " inactive.")
    @ApiProblems({"wallet-not-found"})
    @GetMapping
    @RequiresPermission(Permission.PAYOUTS_VIEW)
    public DestinationListResponse list(
            ActiveOrganization active,
            @Parameter(description = "The wallet's identifier.") @PathVariable UUID walletId) {
        return new DestinationListResponse(destinations.list(active, walletId).stream()
                .map(DestinationResponse::of)
                .toList());
    }

    /**
     * Adds a bank account to an active wallet in COP whose holder has an identity document (422
     * payout-destination-document-required otherwise). The bank's name comes from the bank's directory; a code the
     * directory does not list is kept without a name. The same account active on the wallet is 409
     * payout-destination-already-exists.
     */
    @Operation(
            summary = "Adds a payout destination to a wallet",
            description = "Adds a bank account that the wallet's payouts can go to, with a copy of the holder's name"
                    + " and identity document as the wallet has them now. Only an active wallet in COP whose holder"
                    + " has a document takes destinations, and a wallet has one active destination per bank code and"
                    + " account number. The bank's name comes from the simulated bank's directory; a code the"
                    + " directory does not list is kept without a name, and the simulated bank rejects payouts to it"
                    + " with `RC01`. An organization that is not yet a participant of the simulated instant-payment"
                    + " rail is enrolled first. Answers 201 with the active destination.")
    @ApiProblems({
        "wallet-not-found",
        "payout-destination-already-exists",
        "wallet-takes-no-payouts",
        "payout-destination-document-required",
        "rail-unavailable",
        "bank-unavailable"
    })
    @ApiResponse(responseCode = "201", description = "Created", useReturnTypeSchema = true)
    @PostMapping
    @RequiresPermission(Permission.PAYOUTS_REQUEST)
    public ResponseEntity<DestinationResponse> add(
            ActiveOrganization active,
            @Parameter(description = "The wallet's identifier.") @PathVariable UUID walletId,
            IdempotencyKey idempotencyKey,
            @Valid @RequestBody DestinationRequest body) {
        IdempotencyScope scope = IdempotencyScope.organization(active.organizationId());
        Optional<ResponseEntity<DestinationResponse>> replayed =
                idempotency.replay(idempotencyKey, scope, active.actorId());
        if (replayed.isPresent()) {
            return replayed.get();
        }
        String bankName =
                destinations.bankName(active, walletId, body.bankCode()).orElse(null);
        NewDestination request = new NewDestination(body.bankCode(), body.accountType(), body.accountNumber());
        return idempotency.execute(idempotencyKey, scope, active.actorId(), () -> {
            DestinationResponse added = DestinationResponse.of(destinations.add(active, walletId, request, bankName));
            // No Location: no route reads one destination; the wallet's list does (ADR 297).
            return ResponseEntity.status(HttpStatus.CREATED).body(added);
        });
    }

    /** Deactivates a destination: it takes no more payouts. Deactivating it again answers it as it is. */
    @Operation(
            summary = "Deactivates a payout destination",
            description = "Deactivates one of the wallet's destinations: it takes no new payouts and is never active"
                    + " again, although the same bank account may be added again as a new destination. Payouts"
                    + " already requested to it go ahead. An inactive destination is answered as it is.")
    @ApiProblems({"payout-destination-not-found"})
    @PostMapping("/{destinationId}/deactivate")
    @RequiresPermission(Permission.PAYOUTS_REQUEST)
    public DestinationResponse deactivate(
            ActiveOrganization active,
            @Parameter(description = "The wallet's identifier.") @PathVariable UUID walletId,
            @Parameter(description = "The destination's identifier.") @PathVariable UUID destinationId) {
        return DestinationResponse.of(destinations.deactivate(active, walletId, destinationId));
    }
}
