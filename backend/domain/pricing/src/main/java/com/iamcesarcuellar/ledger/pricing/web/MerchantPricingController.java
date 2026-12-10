package com.iamcesarcuellar.ledger.pricing.web;

import com.iamcesarcuellar.ledger.common.idempotency.Idempotency;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyKey;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyScope;
import com.iamcesarcuellar.ledger.common.problem.ApiProblems;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.pricing.Rail;
import com.iamcesarcuellar.ledger.pricing.internal.PriceService;
import com.iamcesarcuellar.ledger.pricing.web.PricingRequests.FeeRequest;
import com.iamcesarcuellar.ledger.pricing.web.PricingRequests.ReleaseRequest;
import com.iamcesarcuellar.ledger.pricing.web.PricingResponses.FeeTariffResponse;
import com.iamcesarcuellar.ledger.pricing.web.PricingResponses.MerchantPricingResponse;
import com.iamcesarcuellar.ledger.pricing.web.PricingResponses.ReleaseDelayResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * What a merchant pays and when its money is available: its exceptions to the organization's fee and release delay,
 * each with its history. Only merchants' wallets have them (422 wallet-not-a-merchant). Changes accept an
 * Idempotency-Key. A merchant's withholding summary is among the reports ({@link WithholdingSummaryController}).
 */
@RestController
@RequestMapping("/api/v1/wallets/{walletId}")
public class MerchantPricingController {

    private final PriceService prices;
    private final Idempotency idempotency;

    public MerchantPricingController(PriceService prices, Idempotency idempotency) {
        this.prices = prices;
        this.idempotency = idempotency;
    }

    /** The merchant's exceptions and what applies to it now: its exception, the organization's default, or nothing. */
    @Operation(
            summary = "Reads a merchant's price exceptions and what applies now",
            description = "Reads a merchant's exceptions to the organization's fee and release delay, each with its"
                    + " history, and what applies to the merchant now: its exception while it is on, otherwise the"
                    + " organization's default while it is on, otherwise nothing.")
    @ApiProblems({"wallet-not-found", "wallet-not-a-merchant"})
    @GetMapping("/pricing")
    @RequiresPermission(Permission.PRICING_VIEW)
    public MerchantPricingResponse get(
            ActiveOrganization active,
            @Parameter(description = "The identifier of the merchant's wallet.") @PathVariable UUID walletId) {
        return MerchantPricingResponse.of(prices.merchant(active, walletId));
    }

    /** A new version of the merchant's exception to the fee, which replaces the default entirely; {@code enabled} false ends it. */
    @Operation(
            summary = "Sets a new version of a merchant's fee exception",
            description = "Adds a version of the merchant's exception to the organization's fee, which replaces the"
                    + " default entirely while it is on: its rate of the payment's amount, rounded half up, plus a"
                    + " fixed part, the sum raised to the minimum and lowered to the maximum when they are given. With"
                    + " `enabled` false the exception ends, and the organization's fee, if it is on, applies to the"
                    + " merchant again. A version applies to the payments credited from its `effectiveFrom` on."
                    + " Answers 201 with the new version.")
    @ApiProblems({"wallet-not-found", "wallet-not-a-merchant"})
    @ApiResponse(responseCode = "201", description = "Created", useReturnTypeSchema = true)
    @PostMapping("/pricing/fee")
    @RequiresPermission(Permission.PRICING_MANAGE)
    public ResponseEntity<FeeTariffResponse> changeFee(
            ActiveOrganization active,
            @Parameter(description = "The identifier of the merchant's wallet.") @PathVariable UUID walletId,
            IdempotencyKey idempotencyKey,
            @Valid @RequestBody FeeRequest body) {
        return created(
                active,
                idempotencyKey,
                () -> FeeTariffResponse.of(prices.changeFee(
                        active,
                        walletId,
                        body.rail() == null ? Rail.INSTANT : body.rail(),
                        PricingController.change(body))));
    }

    /** A new version of the merchant's own release delay, in seconds; {@code enabled} false sends it back to the default. */
    @Operation(
            summary = "Sets a new version of a merchant's release delay",
            description = "Adds a version of the merchant's own release delay, which replaces the organization's"
                    + " while it is on: how long its money from an incoming payment stays set apart with a hold after"
                    + " the payment is credited, 0 for available at once. With `enabled` false the exception ends"
                    + " and the organization's delay applies again. A version applies to the payments credited from"
                    + " its `effectiveFrom` on. Answers 201 with the new version.")
    @ApiProblems({"wallet-not-found", "wallet-not-a-merchant", "release-delay-out-of-range"})
    @ApiResponse(responseCode = "201", description = "Created", useReturnTypeSchema = true)
    @PostMapping("/pricing/release")
    @RequiresPermission(Permission.PRICING_MANAGE)
    public ResponseEntity<ReleaseDelayResponse> changeRelease(
            ActiveOrganization active,
            @Parameter(description = "The identifier of the merchant's wallet.") @PathVariable UUID walletId,
            IdempotencyKey idempotencyKey,
            @Valid @RequestBody ReleaseRequest body) {
        return created(
                active,
                idempotencyKey,
                () -> ReleaseDelayResponse.of(prices.changeRelease(
                        active, walletId, body.enabled() == null || body.enabled(), body.delaySeconds())));
    }

    private <T> ResponseEntity<T> created(ActiveOrganization active, IdempotencyKey key, Supplier<T> change) {
        return idempotency.execute(
                key,
                IdempotencyScope.organization(active.organizationId()),
                active.actorId(),
                () -> ResponseEntity.status(HttpStatus.CREATED).body(change.get()));
    }
}
