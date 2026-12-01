package com.iamcesarcuellar.ledger.pricing;

import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import java.util.UUID;
import org.springframework.http.HttpStatus;

/**
 * The problems of pricing. Each slug is documented in docs/api/problems.md. Pricing also reports the accounts module's
 * wallet-not-found and document-invalid (the withholding agent's NIT), and invalid-request for fields out of range.
 */
public final class PricingProblems {

    public static final String WITHHOLDING_RULE_NOT_FOUND = "withholding-rule-not-found";
    public static final String WITHHOLDING_AGENT_REQUIRED = "withholding-agent-required";
    public static final String WITHHOLDING_RATES_EXCEED_TOTAL = "withholding-rates-exceed-total";
    public static final String TOO_MANY_WITHHOLDING_RULES = "too-many-withholding-rules";
    public static final String RELEASE_DELAY_OUT_OF_RANGE = "release-delay-out-of-range";
    public static final String WALLET_NOT_A_MERCHANT = "wallet-not-a-merchant";
    public static final String MERCHANT_DOCUMENT_REQUIRED = "merchant-document-required";

    private PricingProblems() {}

    public static ApiProblem withholdingRuleNotFound() {
        return new ApiProblem(
                HttpStatus.NOT_FOUND,
                WITHHOLDING_RULE_NOT_FOUND,
                "Withholding rule not found",
                "No withholding rule with that identifier exists in this organization.");
    }

    /** No rule is switched on, and no withholding summary made, before the organization's withholding agent details exist. */
    public static ApiProblem withholdingAgentRequired() {
        return new ApiProblem(
                HttpStatus.UNPROCESSABLE_CONTENT,
                WITHHOLDING_AGENT_REQUIRED,
                "Withholding agent details required",
                "Give the organization's details as withholding agent (legal name, NIT, address and city) first.");
    }

    public static ApiProblem withholdingRatesExceedTotal(long total) {
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        WITHHOLDING_RATES_EXCEED_TOTAL,
                        "Withholdings exceed the total",
                        "The rates of the withholding rules that are on would add up to " + total
                                + " thousandths of a percent; " + "they add up to at most "
                                + PricingLimits.MAX_TOTAL_WITHHOLDING_RATE + " (100 %).")
                .with("pointer", "#/rate")
                .with("total", total)
                .with("maximum", PricingLimits.MAX_TOTAL_WITHHOLDING_RATE);
    }

    public static ApiProblem tooManyWithholdingRules() {
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        TOO_MANY_WITHHOLDING_RULES,
                        "Too many withholding rules",
                        "At most " + PricingLimits.MAX_ENABLED_WITHHOLDINGS + " withholding rules are on at once.")
                .with("pointer", "#/enabled")
                .with("maximum", PricingLimits.MAX_ENABLED_WITHHOLDINGS);
    }

    public static ApiProblem releaseDelayOutOfRange() {
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        RELEASE_DELAY_OUT_OF_RANGE,
                        "Release delay out of range",
                        "A release delay is 0 seconds (available at once) or from "
                                + PricingLimits.MIN_RELEASE_DELAY.toSeconds() + " to "
                                + PricingLimits.MAX_RELEASE_DELAY.toSeconds() + " seconds (1 minute to 30 days).")
                .with("pointer", "#/delaySeconds")
                .with("minimum", PricingLimits.MIN_RELEASE_DELAY.toSeconds())
                .with("maximum", PricingLimits.MAX_RELEASE_DELAY.toSeconds());
    }

    /** Exceptions, release delays of their own and withholding summaries are for merchants; customers pay no fee. */
    public static ApiProblem walletNotAMerchant(UUID walletId) {
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        WALLET_NOT_A_MERCHANT,
                        "Not a merchant's wallet",
                        "Only merchants pay fees, have their money released on a schedule and receive withholding summaries.")
                .with("walletId", walletId);
    }

    public static ApiProblem merchantDocumentRequired(UUID walletId) {
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        MERCHANT_DOCUMENT_REQUIRED,
                        "Merchant's document required",
                        "A withholding summary names the merchant by its identity document, and this holder has none yet.")
                .with("walletId", walletId);
    }
}
