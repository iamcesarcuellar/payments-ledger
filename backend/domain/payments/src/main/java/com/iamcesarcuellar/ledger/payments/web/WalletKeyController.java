package com.iamcesarcuellar.ledger.payments.web;

import com.iamcesarcuellar.ledger.common.idempotency.Idempotency;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyKey;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyScope;
import com.iamcesarcuellar.ledger.common.problem.ApiProblems;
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
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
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
    @Operation(
            summary = "Lists the payment keys of a wallet",
            description = "Reads every payment key the wallet has had at the simulated instant-payment rail,"
                    + " whatever its status.")
    @ApiProblems({"wallet-not-found"})
    @GetMapping("/payment-keys")
    @RequiresPermission(Permission.KEYS_VIEW)
    public KeyListResponse list(
            ActiveOrganization active,
            @Parameter(description = "The wallet's identifier.") @PathVariable UUID walletId) {
        return new KeyListResponse(
                keys.list(active, walletId).stream().map(KeyResponse::of).toList());
    }

    /**
     * Registers a key in the ledger and in the rail's directory, or in neither: 201 with the key active; 409
     * key-already-registered when it belongs to another wallet or another account of the directory; 503
     * rail-unavailable when the rail did not answer (nothing stays registered).
     */
    @Operation(
            summary = "Registers a payment key for a wallet",
            description = "Registers a key that names the wallet at the simulated instant-payment rail: in the"
                    + " ledger and in the rail's directory, or in neither. Only an active wallet in COP takes keys,"
                    + " and the organization's first key also enrolls it as a participant of the rail. The ledger"
                    + " writes the value of `document` (the holder's document), `alphanumeric` and `merchant_code`"
                    + " keys; `mobile` and `email` keys take the value given. When the rail gives the key to another"
                    + " account, the key ends refused; when the rail does not answer, the key stays pending, and the"
                    + " ledger later takes it out of the rail's directory and refuses it, unless a retry of the same"
                    + " request registers it first. Answers 201 with the key active.")
    @ApiProblems({
        "wallet-not-found",
        "key-registration-in-progress",
        "key-already-registered",
        "key-not-active",
        "wallet-takes-no-keys",
        "key-type-not-allowed",
        "key-value-invalid",
        "rail-unavailable"
    })
    @ApiResponse(responseCode = "201", description = "Created", useReturnTypeSchema = true)
    @PostMapping("/payment-keys")
    @RequiresPermission(Permission.KEYS_MANAGE)
    public ResponseEntity<KeyResponse> register(
            ActiveOrganization active,
            @Parameter(description = "The wallet's identifier.") @PathVariable UUID walletId,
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
                    ? PaymentsProblems.keyAlreadyRegistered(body.type(), null, walletId)
                    : PaymentsProblems.railUnavailable();
        }
        return idempotency.execute(idempotencyKey, scope, active.actorId(), () -> {
            WalletKey key = keys.activate(pending.key().id());
            // No Location: no route reads one key; the wallet's list does (ADR 297).
            return ResponseEntity.status(HttpStatus.CREATED).body(KeyResponse.of(key));
        });
    }

    /** Cancels the key: no payment reaches it any more, in the ledger or in the rail. A cancelled key is answered as it is. */
    @Operation(
            summary = "Cancels a payment key of a wallet",
            description = "Takes an active key out of use: from the moment it is cancelling no payment reaches it,"
                    + " and it is cancelled once the simulated instant-payment rail has taken it out of its"
                    + " directory. A cancelled key is answered as it is; for a key still cancelling, the rail is"
                    + " asked again. When the rail does not answer, the key stays cancelling until the ledger"
                    + " finishes the cancellation with the rail.")
    @ApiProblems({"key-not-found", "key-not-active", "rail-unavailable"})
    @PostMapping("/payment-keys/{keyId}/cancel")
    @RequiresPermission(Permission.KEYS_MANAGE)
    public KeyResponse cancel(
            ActiveOrganization active,
            @Parameter(description = "The wallet's identifier.") @PathVariable UUID walletId,
            @Parameter(description = "The key's identifier.") @PathVariable UUID keyId) {
        return KeyResponse.of(keys.cancel(active, walletId, keyId));
    }

    /**
     * A QR code for one of the wallet's active keys: static without an amount; dynamic with an amount (in minor
     * units of COP) and a reference, generated when none is given. For the simulated rail only.
     */
    @Operation(
            summary = "Generates the content of a QR code for an active payment key",
            description = "Answers JSON (application/json), not an image: `content` is the text to encode in a QR"
                    + " image, made of data objects that carry the key, the holder's name, a city and a merchant"
                    + " category, closed by a CRC-16 checksum. Without `amount` the code is static and the payer"
                    + " types the amount; with one it is dynamic and also carries the amount and a reference, which"
                    + " reaches the ledger with the payment. The key travels under an identifier of the simulator's"
                    + " own, so only the simulated instant-payment rail reads the code. Nothing is recorded.")
    @ApiProblems({"wallet-not-found", "key-not-found", "key-not-active", "payment-amount-out-of-range"})
    @GetMapping("/payment-keys/{keyId}/qr-code")
    @RequiresPermission(Permission.KEYS_MANAGE)
    public QrCodeResponse qr(
            ActiveOrganization active,
            @Parameter(description = "The wallet's identifier.") @PathVariable UUID walletId,
            @Parameter(description = "The key's identifier.") @PathVariable UUID keyId,
            @Parameter(
                            description = "The amount the payer pays, in the minor unit of its currency: from 1 to the"
                                    + " most an instant payment takes, 1,211,000,000 (COP 12,110,000) by default. Left out, the"
                                    + " code is static and the payer types the amount.",
                            schema = @Schema(type = "integer", format = "int64", minimum = "1"))
                    @RequestParam(required = false)
                    Long amount,
            @Parameter(
                            description =
                                    "The reference a dynamic code carries: 1 to 25 letters, digits or hyphens, only"
                                            + " with `amount`. Left out, the ledger generates `QR-` and 8 characters.",
                            schema = @Schema(type = "string", pattern = "^[A-Za-z0-9-]{1,25}$"))
                    @RequestParam(required = false)
                    String reference,
            @Parameter(
                            description = "The merchant category the code carries: four digits; `0000` when left out.",
                            schema = @Schema(type = "string", pattern = "^[0-9]{4}$"))
                    @RequestParam(required = false)
                    String merchantCategory) {
        return QrCodeResponse.of(codes.generate(
                active,
                walletId,
                keyId,
                amount,
                reference == null || reference.isBlank() ? null : reference.strip(),
                merchantCategory == null || merchantCategory.isBlank() ? null : merchantCategory.strip()));
    }
}
