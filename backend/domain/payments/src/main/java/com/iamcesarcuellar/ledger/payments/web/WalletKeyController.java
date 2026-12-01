package com.iamcesarcuellar.ledger.payments.web;

import com.iamcesarcuellar.ledger.common.idempotency.Idempotency;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyKey;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyScope;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.payments.PaymentsProblems;
import com.iamcesarcuellar.ledger.payments.internal.QrService;
import com.iamcesarcuellar.ledger.payments.internal.WalletKey;
import com.iamcesarcuellar.ledger.payments.internal.WalletKeyService;
import com.iamcesarcuellar.ledger.payments.internal.WalletKeyService.PendingKey;
import com.iamcesarcuellar.ledger.payments.rail.InstantPaymentRail.KeyRegistration;
import com.iamcesarcuellar.ledger.payments.web.PaymentsRequests.RegisterKeyRequest;
import com.iamcesarcuellar.ledger.payments.web.PaymentsResponses.KeyListResponse;
import com.iamcesarcuellar.ledger.payments.web.PaymentsResponses.KeyResponse;
import com.iamcesarcuellar.ledger.payments.web.PaymentsResponses.QrCodeResponse;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The payment keys of a wallet and its QR codes. Registering a key requires an Idempotency-Key: it takes the key
 * in the rail's directory. Cancelling is idempotent by nature and takes none.
 */
@RestController
@RequestMapping("/api/v1/wallets/{walletId}")
public class WalletKeyController {

    private final WalletKeyService keys;
    private final QrService codes;
    private final Idempotency idempotency;

    public WalletKeyController(WalletKeyService keys, QrService codes, Idempotency idempotency) {
        this.keys = keys;
        this.codes = codes;
        this.idempotency = idempotency;
    }

    /** Every key the wallet has had, newest first, whatever its status. */
    @GetMapping("/payment-keys")
    @RequiresPermission(Permission.KEYS_VIEW)
    public KeyListResponse list(ActiveOrganization active, @PathVariable UUID walletId) {
        return new KeyListResponse(
                keys.list(active, walletId).stream().map(KeyResponse::of).toList());
    }

    /**
     * Registers a key in the ledger and in the rail's directory, or in neither: 201 with the key active; 409
     * key-already-registered when it belongs to another wallet or another account of the directory; 503
     * rail-unavailable when the rail did not answer (nothing stays registered).
     */
    @PostMapping("/payment-keys")
    @RequiresPermission(Permission.KEYS_MANAGE)
    public ResponseEntity<KeyResponse> register(
            ActiveOrganization active,
            @PathVariable UUID walletId,
            @IdempotencyKey.Required IdempotencyKey idempotencyKey,
            @Valid @RequestBody RegisterKeyRequest body) {
        active.require(Permission.KEYS_MANAGE);
        IdempotencyScope scope = IdempotencyScope.organization(active.organizationId());
        Optional<ResponseEntity<KeyResponse>> replayed = idempotency.replay(idempotencyKey, scope, active.actorId());
        if (replayed.isPresent()) {
            return replayed.get();
        }
        PendingKey pending = keys.prepare(active, walletId, body.type(), body.value(), idempotencyKey.value());
        KeyRegistration.Result result = keys.register(pending);
        if (result != KeyRegistration.Result.DONE) {
            keys.refuse(pending, result);
            throw result == KeyRegistration.Result.TAKEN
                    ? PaymentsProblems.keyAlreadyRegistered(body.type(), null)
                    : PaymentsProblems.railUnavailable();
        }
        return idempotency.execute(idempotencyKey, scope, active.actorId(), () -> {
            WalletKey key = keys.activate(pending.key().id());
            return ResponseEntity.created(URI.create("/api/v1/wallets/" + walletId + "/payment-keys/" + key.id()))
                    .body(KeyResponse.of(key));
        });
    }

    /** Cancels the key: no payment reaches it any more, in the ledger or in the rail. A cancelled key is answered as it is. */
    @PostMapping("/payment-keys/{keyId}/cancel")
    @RequiresPermission(Permission.KEYS_MANAGE)
    public KeyResponse cancel(ActiveOrganization active, @PathVariable UUID walletId, @PathVariable UUID keyId) {
        return KeyResponse.of(keys.cancel(active, walletId, keyId));
    }

    /**
     * A QR code for one of the wallet's active keys: static without an amount; dynamic with an amount (in minor
     * units of COP) and a reference, generated when none is given. For the simulated rail only.
     */
    @GetMapping("/payment-keys/{keyId}/qr-code")
    @RequiresPermission(Permission.KEYS_MANAGE)
    public QrCodeResponse qr(
            ActiveOrganization active,
            @PathVariable UUID walletId,
            @PathVariable UUID keyId,
            @RequestParam(required = false) Long amount,
            @RequestParam(required = false) String reference,
            @RequestParam(required = false) String merchantCategory) {
        return QrCodeResponse.of(codes.generate(
                active,
                walletId,
                keyId,
                amount,
                reference == null || reference.isBlank() ? null : reference.strip(),
                merchantCategory == null || merchantCategory.isBlank() ? null : merchantCategory.strip()));
    }
}
