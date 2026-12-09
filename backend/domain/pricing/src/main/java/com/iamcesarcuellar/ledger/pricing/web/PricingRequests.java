package com.iamcesarcuellar.ledger.pricing.web;

import com.iamcesarcuellar.ledger.pricing.PricingLimits;
import com.iamcesarcuellar.ledger.pricing.Rail;
import com.iamcesarcuellar.ledger.pricing.Rates;
import com.iamcesarcuellar.ledger.pricing.WithholdingTax;
import io.swagger.v3.oas.annotations.media.Schema;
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
     * optional bounds. {@code enabled} false ends the tariff (the other fields are then not applied, though their bounds
     * are still checked). {@code rail} is the instant-payment rail when absent.
     */
    public record FeeRequest(
            @Schema(
                    description = "The rail the fee is for; `instant` when left out. `instant`: the "
                            + "simulated instant-payment rail.")
            Rail rail,

            @Schema(
                    description = "Whether the version sets a fee; true when left out. False ends it: for "
                            + "the organization's fee, merchants without an exception that is on pay none; "
                            + "for an exception, the organization's fee, if it is on, applies to the merchant "
                            + "again.")
            Boolean enabled,

            @Schema(
                    description = "The fee's rate of the payment's amount, in thousandths of a percent "
                            + "(1200 is 1.2 %): from 0 to 100,000. Required while `enabled` is true; a "
                            + "version with `enabled` false keeps none.")
            @Min(0)
            @Max(Rates.SCALE)
            Integer rate,

            @Schema(
                    description = "The fee's fixed part, added to what the rate gives, in the minor unit of "
                            + "its currency: from 0 to 999,999,999,999,999. Required while `enabled` is "
                            + "true; a version with `enabled` false keeps none.")
            @Min(0)
            @Max(PricingLimits.MAX_AMOUNT)
            Long fixedAmount,

            @Schema(
                    description = "What the fee is raised to when the rate and the fixed part give less, in "
                            + "the minor unit of its currency: from 0 to 999,999,999,999,999, and not above "
                            + "`maximumAmount`. No minimum when left out; a version with `enabled` false "
                            + "keeps none.")
            @Min(0)
            @Max(PricingLimits.MAX_AMOUNT)
            Long minimumAmount,

            @Schema(
                    description = "What the fee is lowered to when the rate and the fixed part give more, "
                            + "in the minor unit of its currency: from 0 to 999,999,999,999,999. No maximum "
                            + "when left out; a version with `enabled` false keeps none.")
            @Min(0)
            @Max(PricingLimits.MAX_AMOUNT)
            Long maximumAmount) {}

    /** A new version of the VAT rate on the fee; zero is allowed. */
    public record VatRequest(
            @Schema(
                    description = "The VAT rate on the fee, in thousandths of a percent (1200 is 1.2 %): "
                            + "from 0 to 100,000.")
            @NotNull
            @Min(0)
            @Max(Rates.SCALE)
            Integer rate) {}

    /** A new version of a release delay, in seconds; {@code enabled} false ends a merchant's exception. */
    public record ReleaseRequest(
            @Schema(
                    description = "Whether the version sets a delay; true when left out. The organization's "
                            + "delay is always on, so false is refused for it; for a merchant, false ends "
                            + "its exception, and the organization's delay applies again.")
            Boolean enabled,

            @Schema(
                    description = "How long a merchant's money from a payment stays set apart after the "
                            + "payment is credited, in seconds: 0 for available at once, or from 60 to "
                            + "2,592,000 (one minute to 30 days). Required while `enabled` is true; a "
                            + "version with `enabled` false keeps none.")
            Integer delaySeconds) {}

    /** The organization's details as withholding agent; the NIT with its check digit, as in 999000222-3. */
    public record AgentRequest(
            @Schema(
                    description = "The organization's legal name: at most 200 characters, not blank; the "
                            + "spaces around it are dropped.")
            @NotBlank
            @Size(max = 200)
            String legalName,

            @Schema(
                    description = "The organization's NIT, at most 40 characters: 5 to 15 digits and the "
                            + "check digit the number gives, with or without a hyphen between them; dots "
                            + "and spaces are dropped. It is kept as the digits, a hyphen and the check "
                            + "digit, as in 999000222-3.")
            @NotBlank
            @Size(max = 40)
            String nit,

            @Schema(
                    description = "The organization's address: at most 200 characters, not blank; the "
                            + "spaces around it are dropped.")
            @NotBlank
            @Size(max = 200)
            String address,

            @Schema(
                    description = "The city of the address: at most 100 characters, not blank; the spaces "
                            + "around it are dropped. Withholding summaries carry it as their `city`.")
            @NotBlank
            @Size(max = 100)
            String city) {}

    /** A new withholding rule; it is on unless {@code enabled} is false. */
    public record CreateRuleRequest(
            @Schema(
                    description = "The tax the rule withholds on account of, the label it carries on "
                            + "withholding summaries; it never changes. `income`: income tax; `vat`: VAT; "
                            + "`ica`: ICA.")
            @NotNull
            WithholdingTax tax,

            @Schema(
                    description = "The rule's name, which withholding summaries carry as a line's "
                            + "concept: at most 120 characters, not blank; the spaces around it are "
                            + "dropped.")
            @NotBlank
            @Size(max = 120)
            String name,

            @Schema(
                    description = "The rule's rate of each payment's amount, in thousandths of a percent "
                            + "(1200 is 1.2 %): from 1 to 100,000.")
            @NotNull
            @Min(1)
            @Max(Rates.SCALE)
            Integer rate,

            @Schema(description = "Whether the rule is on; true when left out.")
            Boolean enabled) {}

    /** A new version of a withholding rule. */
    public record RuleVersionRequest(
            @Schema(
                    description = "The rule's name from this version on: at most 120 characters, not "
                            + "blank; the spaces around it are dropped.")
            @NotBlank
            @Size(max = 120)
            String name,

            @Schema(
                    description = "The rule's rate from this version on, in thousandths of a percent "
                            + "(1200 is 1.2 %): from 1 to 100,000.")
            @NotNull
            @Min(1)
            @Max(Rates.SCALE)
            Integer rate,

            @Schema(description = "Whether the rule is on from this version on.") @NotNull
            Boolean enabled) {}
}
