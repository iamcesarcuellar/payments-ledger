package com.iamcesarcuellar.ledger.pricing.web;

import com.iamcesarcuellar.ledger.pricing.PricingLimits;
import com.iamcesarcuellar.ledger.pricing.Rail;
import com.iamcesarcuellar.ledger.pricing.Rates;
import com.iamcesarcuellar.ledger.pricing.WithholdingTax;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Request bodies of the pricing endpoints. Rates are integers in thousandths of a percent; amounts in minor units. */
public final class PricingRequests {

    private PricingRequests() {}

    /**
     * A new version of a fee: {@code rate} of the amount, rounded half up, plus {@code fixedAmount}, kept within the
     * optional bounds. {@code enabled} false ends the tariff (the other fields are then ignored). {@code rail} is the
     * instant-payment rail when absent.
     */
    public record FeeRequest(
            Rail rail,
            Boolean enabled,
            @Min(0) @Max(Rates.SCALE) Integer rate,
            @Min(0) @Max(PricingLimits.MAX_AMOUNT) Long fixedAmount,
            @Min(0) @Max(PricingLimits.MAX_AMOUNT) Long minimumAmount,
            @Min(0) @Max(PricingLimits.MAX_AMOUNT) Long maximumAmount) {}

    /** A new version of the VAT rate on the fee; zero is allowed. */
    public record VatRequest(
            @NotNull @Min(0) @Max(Rates.SCALE) Integer rate) {}

    /** A new version of a release delay, in seconds; {@code enabled} false ends a merchant's exception. */
    public record ReleaseRequest(Boolean enabled, Integer delaySeconds) {}

    /** The organization's details as withholding agent; the NIT with its check digit, as in 999000222-3. */
    public record AgentRequest(
            @NotBlank @Size(max = 200) String legalName,
            @NotBlank @Size(max = 40) String nit,
            @NotBlank @Size(max = 200) String address,
            @NotBlank @Size(max = 100) String city) {}

    /** A new withholding rule; it is on unless {@code enabled} is false. */
    public record CreateRuleRequest(
            @NotNull WithholdingTax tax,
            @NotBlank @Size(max = 120) String name,
            @NotNull @Min(1) @Max(Rates.SCALE) Integer rate,
            Boolean enabled) {}

    /** A new version of a withholding rule. */
    public record RuleVersionRequest(
            @NotBlank @Size(max = 120) String name,
            @NotNull @Min(1) @Max(Rates.SCALE) Integer rate,
            @NotNull Boolean enabled) {}
}
