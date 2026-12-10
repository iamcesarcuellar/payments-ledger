package com.iamcesarcuellar.ledger.pricing.web;

import com.iamcesarcuellar.ledger.accounts.DocumentType;
import com.iamcesarcuellar.ledger.common.ids.ActorKind;
import com.iamcesarcuellar.ledger.common.ids.Actors;
import com.iamcesarcuellar.ledger.common.privacy.Masks;
import com.iamcesarcuellar.ledger.pricing.PricingLimits;
import com.iamcesarcuellar.ledger.pricing.Rail;
import com.iamcesarcuellar.ledger.pricing.WithholdingTax;
import com.iamcesarcuellar.ledger.pricing.internal.ChargeRepository.SummaryLine;
import com.iamcesarcuellar.ledger.pricing.internal.FeeTariff;
import com.iamcesarcuellar.ledger.pricing.internal.PriceService.History;
import com.iamcesarcuellar.ledger.pricing.internal.PriceService.MerchantView;
import com.iamcesarcuellar.ledger.pricing.internal.PriceService.PricingView;
import com.iamcesarcuellar.ledger.pricing.internal.PriceService.RuleView;
import com.iamcesarcuellar.ledger.pricing.internal.PriceService.Source;
import com.iamcesarcuellar.ledger.pricing.internal.ReleaseDelay;
import com.iamcesarcuellar.ledger.pricing.internal.VatRate;
import com.iamcesarcuellar.ledger.pricing.internal.WithholdingAgent;
import com.iamcesarcuellar.ledger.pricing.internal.WithholdingSummaryService.WithholdingSummary;
import com.iamcesarcuellar.ledger.pricing.internal.WithholdingVersion;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Function;

/**
 * Response bodies of the pricing endpoints. Rates are integers in thousandths of a percent (1200 is 1.2 %); amounts
 * are integers of the minor unit of COP; delays are seconds. Each history lists the version in force first.
 */
public final class PricingResponses {

    private PricingResponses() {}

    /** A history: the version in force (the latest; null when there was never one) and every version, newest first. */
    public record HistoryResponse<T>(
            @Schema(description = "The version in force: the latest; null when there was never one.")
            T current,

            @Schema(description = "Every version, newest first.")
            List<T> versions) {

        static <S, R> HistoryResponse<R> of(History<S> history, Function<S, R> map) {
            return new HistoryResponse<>(
                    history.current() == null ? null : map.apply(history.current()),
                    history.versions().stream().map(map).toList());
        }
    }

    /**
     * A version of a fee tariff: the organization's default for the rail when {@code walletId} is null, a merchant's
     * exception otherwise. Not {@code enabled}: the tariff ends there (no fee, or the default again for a merchant).
     */
    public record FeeTariffResponse(
            @Schema(description = "The version's identifier.")
            UUID id,

            @Schema(description = "The rail the fee is for. `instant`: the simulated instant-payment rail.")
            Rail rail,

            @Schema(
                    description = "The identifier of the merchant's wallet, for a merchant's exception; null "
                            + "for the organization's fee.")
            UUID walletId,

            @Schema(
                    description = "Whether the version sets a fee. False ends it: for the organization's "
                            + "fee, merchants without an exception that is on pay none; for an exception, "
                            + "the organization's fee, if it is on, applies to the merchant again.")
            boolean enabled,

            @Schema(
                    description = "The fee's rate of the payment's amount, in thousandths of a percent "
                            + "(1200 is 1.2 %); null when `enabled` is false.")
            Integer rate,

            @Schema(
                    description = "The fee's fixed part, added to what the rate gives, in the minor unit of "
                            + "its currency; null when `enabled` is false.")
            Long fixedAmount,

            @Schema(
                    description = "What the fee is raised to when the rate and the fixed part give less, in "
                            + "the minor unit of its currency; null when there is none.")
            Long minimumAmount,

            @Schema(
                    description = "What the fee is lowered to when the rate and the fixed part give more, "
                            + "in the minor unit of its currency; null when there is none.")
            Long maximumAmount,

            @Schema(description = "The currency, by its ISO 4217 code: always COP.")
            String currency,

            @Schema(
                    description = "When the version takes effect: it applies to the payments credited from "
                            + "then on, until a newer version takes effect.")
            Instant effectiveFrom,

            @Schema(description = "Who set the version: a member's identifier or an API token's.")
            UUID createdBy,

            @Schema(
                    description = "The kind of actor `createdBy` is. `person`: a member signed in to the "
                            + "panel; `token`: an API token of the organization; `system`: the ledger itself.")
            ActorKind createdByKind) {

        static FeeTariffResponse of(FeeTariff fee) {
            return fee == null
                    ? null
                    : new FeeTariffResponse(
                            fee.id(),
                            fee.rail(),
                            fee.walletId(),
                            fee.enabled(),
                            fee.rate(),
                            fee.fixedAmount(),
                            fee.minimumAmount(),
                            fee.maximumAmount(),
                            "COP",
                            fee.effectiveFrom(),
                            fee.createdBy(),
                            Actors.kindOf(fee.createdBy()));
        }
    }

    public record VatRateResponse(
            @Schema(description = "The version's identifier.")
            UUID id,

            @Schema(description = "The VAT rate on the fee, in thousandths of a percent (1200 is 1.2 %).")
            int rate,

            @Schema(
                    description = "When the version takes effect: it applies to the payments credited from "
                            + "then on, until a newer version takes effect.")
            Instant effectiveFrom,

            @Schema(description = "Who set the version: a member's identifier or an API token's.")
            UUID createdBy,

            @Schema(
                    description = "The kind of actor `createdBy` is. `person`: a member signed in to the "
                            + "panel; `token`: an API token of the organization; `system`: the ledger itself.")
            ActorKind createdByKind) {

        static VatRateResponse of(VatRate vat) {
            return new VatRateResponse(
                    vat.id(), vat.rate(), vat.effectiveFrom(), vat.createdBy(), Actors.kindOf(vat.createdBy()));
        }
    }

    public record WithholdingVersionResponse(
            @Schema(description = "The version's identifier.")
            UUID id,

            @Schema(description = "The identifier of the version's rule.")
            UUID ruleId,

            @Schema(
                    description = "The rule's name in this version, which withholding summaries carry as a "
                            + "line's concept.")
            String name,

            @Schema(
                    description = "The rule's rate of each payment's amount in this version, in thousandths "
                            + "of a percent (1200 is 1.2 %).")
            int rate,

            @Schema(description = "Whether the rule is on in this version.")
            boolean enabled,

            @Schema(
                    description = "When the version takes effect: it applies to the payments credited from "
                            + "then on, until a newer version takes effect.")
            Instant effectiveFrom,

            @Schema(description = "Who set the version: a member's identifier or an API token's.")
            UUID createdBy,

            @Schema(
                    description = "The kind of actor `createdBy` is. `person`: a member signed in to the "
                            + "panel; `token`: an API token of the organization; `system`: the ledger itself.")
            ActorKind createdByKind) {

        static WithholdingVersionResponse of(WithholdingVersion version) {
            return new WithholdingVersionResponse(
                    version.id(),
                    version.ruleId(),
                    version.name(),
                    version.rate(),
                    version.enabled(),
                    version.effectiveFrom(),
                    version.createdBy(),
                    Actors.kindOf(version.createdBy()));
        }
    }

    /** A withholding rule: its tax, fixed for ever, the version in force and every version, newest first. */
    public record WithholdingRuleResponse(
            @Schema(description = "The rule's identifier.") UUID id,

            @Schema(
                    description = "The tax the rule withholds on account of, the label it carries on "
                            + "withholding summaries; it never changes. `income`: income tax; `vat`: VAT; "
                            + "`ica`: ICA.")
            WithholdingTax tax,

            @Schema(description = "When the rule was created.")
            Instant createdAt,

            @Schema(description = "Who created the rule: a member's identifier or an API token's.")
            UUID createdBy,

            @Schema(
                    description = "The kind of actor `createdBy` is. `person`: a member signed in to the "
                            + "panel; `token`: an API token of the organization; `system`: the ledger itself.")
            ActorKind createdByKind,

            @Schema(description = "The version in force: the latest.")
            WithholdingVersionResponse current,

            @Schema(description = "Every version of the rule, newest first.")
            List<WithholdingVersionResponse> versions) {

        static WithholdingRuleResponse of(RuleView view) {
            return new WithholdingRuleResponse(
                    view.rule().id(),
                    view.rule().tax(),
                    view.rule().createdAt(),
                    view.rule().createdBy(),
                    Actors.kindOf(view.rule().createdBy()),
                    WithholdingVersionResponse.of(view.current()),
                    view.versions().stream().map(WithholdingVersionResponse::of).toList());
        }
    }

    /** A version of a release delay, in seconds: the default when {@code walletId} is null, an exception otherwise. */
    public record ReleaseDelayResponse(
            @Schema(description = "The version's identifier.")
            UUID id,

            @Schema(
                    description = "The identifier of the merchant's wallet, for a merchant's exception; null "
                            + "for the organization's delay.")
            UUID walletId,

            @Schema(
                    description = "Whether the version sets a delay. Always true for the organization's; "
                            + "false ends a merchant's exception, and the organization's delay applies "
                            + "again.")
            boolean enabled,

            @Schema(
                    description = "How long a merchant's money from a payment stays set apart after the "
                            + "payment is credited, in seconds: 0 for available at once, or from 60 to "
                            + "2,592,000 (one minute to 30 days). Null when `enabled` is false.")
            Integer delaySeconds,

            @Schema(
                    description = "When the version takes effect: it applies to the payments credited from "
                            + "then on, until a newer version takes effect.")
            Instant effectiveFrom,

            @Schema(description = "Who set the version: a member's identifier or an API token's.")
            UUID createdBy,

            @Schema(
                    description = "The kind of actor `createdBy` is. `person`: a member signed in to the "
                            + "panel; `token`: an API token of the organization; `system`: the ledger itself.")
            ActorKind createdByKind) {

        static ReleaseDelayResponse of(ReleaseDelay release) {
            return release == null
                    ? null
                    : new ReleaseDelayResponse(
                            release.id(),
                            release.walletId(),
                            release.enabled(),
                            release.delaySeconds(),
                            release.effectiveFrom(),
                            release.createdBy(),
                            Actors.kindOf(release.createdBy()));
        }
    }

    public record WithholdingAgentResponse(
            @Schema(description = "The version's identifier.")
            UUID id,

            @Schema(description = "The organization's legal name.")
            String legalName,

            @Schema(description = "The organization's NIT: the digits, a hyphen and the check digit.")
            String nit,

            @Schema(description = "The organization's address.")
            String address,

            @Schema(description = "The city of the address.")
            String city,

            @Schema(
                    description = "When the version takes effect; a withholding summary carries the version "
                            + "in force when it is made.")
            Instant effectiveFrom,

            @Schema(description = "Who set the version: a member's identifier or an API token's.")
            UUID createdBy,

            @Schema(
                    description = "The kind of actor `createdBy` is. `person`: a member signed in to the "
                            + "panel; `token`: an API token of the organization; `system`: the ledger itself.")
            ActorKind createdByKind) {

        static WithholdingAgentResponse of(WithholdingAgent agent) {
            return new WithholdingAgentResponse(
                    agent.id(),
                    agent.legalName(),
                    agent.nit(),
                    agent.address(),
                    agent.city(),
                    agent.effectiveFrom(),
                    agent.createdBy(),
                    Actors.kindOf(agent.createdBy()));
        }
    }

    /**
     * The withholding rules, oldest first (the order withholdings are cut in when they do not fit), with the limits:
     * at most {@code maxEnabled} on at once, whose rates add up to at most {@code maxTotalRate} (100 %).
     */
    public record WithholdingsResponse(
            @Schema(description = "The most rules that may be on at once: 10.")
            int maxEnabled,

            @Schema(
                    description = "The most that the rates of the rules that are on may add up to, in "
                            + "thousandths of a percent (1200 is 1.2 %): 100,000, which is 100 %.")
            int maxTotalRate,

            @Schema(description = "How many rules are on, by their versions in force.")
            int enabledCount,

            @Schema(
                    description = "What the rates of the rules that are on add up to, in thousandths of a "
                            + "percent (1200 is 1.2 %).")
            int enabledRate,

            @Schema(
                    description = "The withholding rules, oldest first: the order in which a payment's "
                            + "withholdings are taken, each cut to what is left when they do not fit in its "
                            + "amount.")
            List<WithholdingRuleResponse> rules) {}

    /** Every price of the organization, each with the version in force and its history. */
    public record PricingResponse(
            @Schema(description = "The rail of `fee`. `instant`: the simulated instant-payment rail.")
            Rail rail,

            @Schema(description = "The organization's fee on the rail's incoming payments, with its history.")
            HistoryResponse<FeeTariffResponse> fee,

            @Schema(description = "The VAT rate on the fee, with its history.")
            HistoryResponse<VatRateResponse> vat,

            @Schema(description = "The withholding rules, with their limits.")
            WithholdingsResponse withholdings,

            @Schema(description = "The organization's release delay of merchants' money, with its history.")
            HistoryResponse<ReleaseDelayResponse> release,

            @Schema(description = "The organization's details as withholding agent, with their history.")
            HistoryResponse<WithholdingAgentResponse> agent) {

        static PricingResponse of(PricingView view) {
            return new PricingResponse(
                    view.rail(),
                    HistoryResponse.of(view.fee(), FeeTariffResponse::of),
                    HistoryResponse.of(view.vat(), VatRateResponse::of),
                    new WithholdingsResponse(
                            PricingLimits.MAX_ENABLED_WITHHOLDINGS,
                            PricingLimits.MAX_TOTAL_WITHHOLDING_RATE,
                            view.enabledCount(),
                            view.enabledRate(),
                            view.rules().stream()
                                    .map(WithholdingRuleResponse::of)
                                    .toList()),
                    HistoryResponse.of(view.release(), ReleaseDelayResponse::of),
                    HistoryResponse.of(view.agent(), WithholdingAgentResponse::of));
        }
    }

    /** What applies now and where it comes from: merchant (its exception), organization (the default) or none. */
    public record EffectiveFeeResponse(
            @Schema(
                    description = "Where the fee that applies now comes from. `merchant`: the merchant's "
                            + "exception; `organization`: the organization's fee; `none`: no fee applies.",
                    allowableValues = {"merchant", "organization", "none"})
            String source,

            @Schema(description = "The version that applies now; null when `source` is `none`.")
            FeeTariffResponse tariff) {}

    public record EffectiveReleaseResponse(
            @Schema(
                    description = "Where the release delay that applies now comes from. `merchant`: the "
                            + "merchant's exception; `organization`: the organization's delay; `none`: the "
                            + "merchant has no exception that is on, and the organization has no delay, so "
                            + "the money is available at once.",
                    allowableValues = {"merchant", "organization", "none"})
            String source,

            @Schema(description = "The version that applies now; null when `source` is `none`.")
            ReleaseDelayResponse delay) {}

    public record MerchantFeeResponse(
            @Schema(description = "The merchant's exception to the organization's fee, with its history.")
            HistoryResponse<FeeTariffResponse> exception,

            @Schema(description = "The fee that applies to the merchant now.")
            EffectiveFeeResponse effective) {}

    public record MerchantReleaseResponse(
            @Schema(description = "The merchant's exception to the organization's release delay, with its history.")
            HistoryResponse<ReleaseDelayResponse> exception,

            @Schema(description = "The release delay that applies to the merchant now.")
            EffectiveReleaseResponse effective) {}

    /** A merchant's exceptions, each with its history, and what applies to it now. */
    public record MerchantPricingResponse(
            @Schema(description = "The identifier of the merchant's wallet.")
            UUID walletId,

            @Schema(description = "The merchant's fee: its exception and what applies now.")
            MerchantFeeResponse fee,

            @Schema(description = "The merchant's release delay: its exception and what applies now.")
            MerchantReleaseResponse release) {

        static MerchantPricingResponse of(MerchantView view) {
            return new MerchantPricingResponse(
                    view.walletId(),
                    new MerchantFeeResponse(
                            HistoryResponse.of(view.feeException(), FeeTariffResponse::of),
                            new EffectiveFeeResponse(code(view.feeSource()), FeeTariffResponse.of(view.fee()))),
                    new MerchantReleaseResponse(
                            HistoryResponse.of(view.releaseException(), ReleaseDelayResponse::of),
                            new EffectiveReleaseResponse(
                                    code(view.releaseSource()), ReleaseDelayResponse.of(view.release()))));
        }

        private static String code(Source source) {
            return source.name().toLowerCase(Locale.ROOT);
        }
    }

    public record SummaryAgentResponse(
            @Schema(
                    description =
                            "The organization's legal name, from its details as withholding agent in " + "force now.")
            String legalName,

            @Schema(description = "The organization's NIT: the digits, a hyphen and the check digit.")
            String nit,

            @Schema(description = "The organization's address.")
            String address,

            @Schema(description = "The city of the address.")
            String city) {}

    /**
     * The merchant's document on its withholding summary: whole to whoever holds {@code personal.data.view}, since a
     * certificate must name it, and masked to everyone else (ADR 180).
     */
    public record SummaryDocumentResponse(
            @Schema(
                    description = "The kind of document. `cc`: citizenship card; `ce`: foreigner's identity "
                            + "card; `nit`: tax identification number, with its check digit; `pp`: "
                            + "passport.")
            DocumentType type,

            @Schema(
                    description = "The document's number: whole when the caller also holds "
                            + "`personal.data.view`; otherwise masked: four asterisks and its last characters "
                            + "(at most four, and never more than half).")
            String number) {}

    public record SummaryMerchantResponse(
            @Schema(description = "The identifier of the merchant's wallet.")
            UUID walletId,

            @Schema(description = "The name of the wallet's holder, as it is now.")
            String name,

            @Schema(description = "The holder's identity document, as it is now.")
            SummaryDocumentResponse document) {}

    /**
     * One rule at one rate: how many payments it was applied to, their amounts (the base) and what it withheld.
     * {@code concept} is the rule's name as it was applied.
     */
    public record SummaryLineResponse(
            @Schema(description = "The identifier of the withholding rule.")
            UUID ruleId,

            @Schema(
                    description = "The tax the rule withholds on account of. `income`: income tax; `vat`: "
                            + "VAT; `ica`: ICA.")
            WithholdingTax tax,

            @Schema(description = "The rule's name in the version that was applied.")
            String concept,

            @Schema(description = "The rate that was applied, in thousandths of a percent (1200 is 1.2 %).")
            int rate,

            @Schema(description = "How many of the year's payments the rule was applied to with this name and rate.")
            long payments,

            @Schema(description = "What those payments add up to, in the minor unit of its currency.")
            long base,

            @Schema(description = "What the rule withheld from those payments, in the minor unit of its currency.")
            long withheld) {

        static SummaryLineResponse of(SummaryLine line) {
            return new SummaryLineResponse(
                    line.ruleId(),
                    line.tax(),
                    line.concept(),
                    line.rate(),
                    line.payments(),
                    line.base(),
                    line.withheld());
        }
    }

    /**
     * A merchant's withholding summary for a taxable year: the data article 381 of the Estatuto Tributario lists for a
     * certificate of withholding on concepts other than employment, without a signature. {@code city} is where the
     * withholdings were deposited (the agent's city); {@code paymentConcept} a code of what the payments were; payments
     * count while completed and not returned, in the year they were credited in Colombia's time.
     */
    public record WithholdingSummaryResponse(
            @Schema(
                    description = "The year the summary covers: the payments credited from January 1 to "
                            + "December 31 in the America/Bogota time zone.")
            int year,

            @Schema(description = "The city of the withholding agent's address, the same as `agent.city`.")
            String city,

            @Schema(description = "The organization's details as withholding agent, in their version in force now.")
            SummaryAgentResponse agent,

            @Schema(description = "The merchant: its wallet, its holder's name and its document.")
            SummaryMerchantResponse merchant,

            @Schema(description = "The currency, by its ISO 4217 code: always COP.")
            String currency,

            @Schema(
                    description = "What the payments were, as a code: always `incoming_instant_payments`, "
                            + "incoming payments of the simulated instant-payment rail.")
            String paymentConcept,

            @Schema(
                    description = "How many of the merchant's payments credited in the year, and not "
                            + "returned, had a withholding.")
            long payments,

            @Schema(description = "What those payments add up to, in the minor unit of its currency.")
            long totalBase,

            @Schema(
                    description = "What was withheld from them, the sum of the lines' `withheld`, in the "
                            + "minor unit of its currency.")
            long totalWithheld,

            @Schema(
                    description = "One line per withholding rule, name and rate, oldest rule first, then by "
                            + "rate and name; empty when no payment of the year had a withholding.")
            List<SummaryLineResponse> lines,

            @Schema(description = "When the summary was made.")
            Instant generatedAt) {

        static WithholdingSummaryResponse of(WithholdingSummary summary, boolean wholeDocument) {
            WithholdingAgent agent = summary.agent();
            String number = summary.document().number();
            return new WithholdingSummaryResponse(
                    summary.year(),
                    agent.city(),
                    new SummaryAgentResponse(agent.legalName(), agent.nit(), agent.address(), agent.city()),
                    new SummaryMerchantResponse(
                            summary.merchant().id(),
                            summary.merchant().holderName(),
                            new SummaryDocumentResponse(
                                    summary.document().type(), wholeDocument ? number : Masks.masked(number))),
                    summary.currency(),
                    summary.paymentConcept(),
                    summary.payments(),
                    summary.totalBase(),
                    summary.totalWithheld(),
                    summary.lines().stream().map(SummaryLineResponse::of).toList(),
                    summary.generatedAt());
        }
    }
}
