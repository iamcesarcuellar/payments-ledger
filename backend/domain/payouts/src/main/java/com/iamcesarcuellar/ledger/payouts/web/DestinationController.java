package com.iamcesarcuellar.ledger.payouts.web;

import com.iamcesarcuellar.ledger.common.idempotency.Idempotency;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyKey;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyScope;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.payouts.internal.DestinationService;
import com.iamcesarcuellar.ledger.payouts.internal.DestinationService.NewDestination;
import com.iamcesarcuellar.ledger.payouts.web.PayoutsRequests.DestinationRequest;
import com.iamcesarcuellar.ledger.payouts.web.PayoutsResponses.DestinationListResponse;
import com.iamcesarcuellar.ledger.payouts.web.PayoutsResponses.DestinationResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.Optional;
import java.util.UUID;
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
    @GetMapping
    @RequiresPermission(Permission.PAYOUTS_VIEW)
    public DestinationListResponse list(ActiveOrganization active, @PathVariable UUID walletId) {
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
    @PostMapping
    @RequiresPermission(Permission.PAYOUTS_REQUEST)
    public ResponseEntity<DestinationResponse> add(
            ActiveOrganization active,
            @PathVariable UUID walletId,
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
            return ResponseEntity.created(
                            URI.create("/api/v1/wallets/" + walletId + "/payout-destinations/" + added.id()))
                    .body(added);
        });
    }

    /** Deactivates a destination: it takes no more payouts. Deactivating it again answers it as it is. */
    @PostMapping("/{destinationId}/deactivate")
    @RequiresPermission(Permission.PAYOUTS_REQUEST)
    public DestinationResponse deactivate(
            ActiveOrganization active, @PathVariable UUID walletId, @PathVariable UUID destinationId) {
        return DestinationResponse.of(destinations.deactivate(active, walletId, destinationId));
    }
}
