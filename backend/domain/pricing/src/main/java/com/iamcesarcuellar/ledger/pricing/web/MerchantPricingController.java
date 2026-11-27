package com.iamcesarcuellar.ledger.pricing.web;

import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.common.idempotency.Idempotency;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyKey;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyScope;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.pricing.Rail;
import com.iamcesarcuellar.ledger.pricing.internal.WithholdingSummaryService;
import com.iamcesarcuellar.ledger.pricing.internal.PriceService;
import com.iamcesarcuellar.ledger.pricing.web.PricingRequests.FeeRequest;
import com.iamcesarcuellar.ledger.pricing.web.PricingRequests.ReleaseRequest;
import com.iamcesarcuellar.ledger.pricing.web.PricingResponses.WithholdingSummaryResponse;
import com.iamcesarcuellar.ledger.pricing.web.PricingResponses.FeeTariffResponse;
import com.iamcesarcuellar.ledger.pricing.web.PricingResponses.MerchantPricingResponse;
import com.iamcesarcuellar.ledger.pricing.web.PricingResponses.ReleaseDelayResponse;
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
 * each with its history, and its withholding summary for a year. Only merchants' wallets have them (422
 * wallet-not-a-merchant). Changes accept an Idempotency-Key.
 */
@RestController
@RequestMapping("/api/v1/wallets/{walletId}")
public class MerchantPricingController {

    private final PriceService prices;
    private final WithholdingSummaryService summaries;
    private final Idempotency idempotency;

    public MerchantPricingController(PriceService prices, WithholdingSummaryService summaries, Idempotency idempotency) {
        this.prices = prices;
        this.summaries = summaries;
        this.idempotency = idempotency;
    }

    /** The merchant's exceptions and what applies to it now: its exception, the organization's default, or nothing. */
    @GetMapping("/pricing")
    @RequiresPermission(Permission.PRICING_VIEW)
    public MerchantPricingResponse get(ActiveOrganization active, @PathVariable UUID walletId) {
        return MerchantPricingResponse.of(prices.merchant(active, walletId));
    }

    /** A new version of the merchant's exception to the fee, which replaces the default entirely; {@code enabled} false ends it. */
    @PostMapping("/pricing/fee")
    @RequiresPermission(Permission.PRICING_MANAGE)
    public ResponseEntity<FeeTariffResponse> changeFee(ActiveOrganization active, @PathVariable UUID walletId,
            IdempotencyKey idempotencyKey, @Valid @RequestBody FeeRequest body) {
        return created(active, idempotencyKey, () -> FeeTariffResponse.of(prices.changeFee(active, walletId,
                body.rail() == null ? Rail.INSTANT : body.rail(), PricingController.change(body))));
    }

    /** A new version of the merchant's own release delay, in seconds; {@code enabled} false sends it back to the default. */
    @PostMapping("/pricing/release")
    @RequiresPermission(Permission.PRICING_MANAGE)
    public ResponseEntity<ReleaseDelayResponse> changeRelease(ActiveOrganization active, @PathVariable UUID walletId,
            IdempotencyKey idempotencyKey, @Valid @RequestBody ReleaseRequest body) {
        return created(active, idempotencyKey, () -> ReleaseDelayResponse.of(prices.changeRelease(active, walletId,
                body.enabled() == null || body.enabled(), body.delaySeconds())));
    }

    /**
     * The merchant's withholding summary for a taxable year, in Colombia's time: the agent's and the merchant's
     * details and, per withholding rule and rate, the base and what was withheld, over the payments completed and not
     * returned. It carries no signature: issuing certificates is each organization's obligation.
     */
    @GetMapping("/withholding-summaries/{year}")
    @RequiresPermission(Permission.PRICING_VIEW)
    public WithholdingSummaryResponse summary(ActiveOrganization active, @PathVariable UUID walletId, @PathVariable int year) {
        return WithholdingSummaryResponse.of(summaries.summary(active, walletId, year));
    }

    private <T> ResponseEntity<T> created(ActiveOrganization active, IdempotencyKey key, Supplier<T> change) {
        return idempotency.execute(key, IdempotencyScope.organization(active.organizationId()), active.actorId(),
                () -> ResponseEntity.status(HttpStatus.CREATED).body(change.get()));
    }
}
