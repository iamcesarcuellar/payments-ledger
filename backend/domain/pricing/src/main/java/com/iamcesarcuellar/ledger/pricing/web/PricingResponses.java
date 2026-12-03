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

    /** A history: the version in force (the latest; empty when there was never one) and every version, newest first. */
    public record HistoryResponse<T>(T current, List<T> versions) {

        static <S, R> HistoryResponse<R> of(History<S> history, Function<S, R> map) {
            return new HistoryResponse<>(
                    history.current() == null ? null : map.apply(history.current()),
                    history.versions().stream().map(map).toList());
        }
    }

    /**
     * A version of a fee tariff: the organization's default for the rail when {@code walletId} is empty, a merchant's
     * exception otherwise. Not {@code enabled}: the tariff ends there (no fee, or the default again for a merchant).
     */
    public record FeeTariffResponse(
            UUID id,
            Rail rail,
            UUID walletId,
            boolean enabled,
            Integer rate,
            Long fixedAmount,
            Long minimumAmount,
            Long maximumAmount,
            String currency,
            Instant effectiveFrom,
            UUID createdBy,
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

    public record VatRateResponse(UUID id, int rate, Instant effectiveFrom, UUID createdBy, ActorKind createdByKind) {

        static VatRateResponse of(VatRate vat) {
            return new VatRateResponse(
                    vat.id(), vat.rate(), vat.effectiveFrom(), vat.createdBy(), Actors.kindOf(vat.createdBy()));
        }
    }

    public record WithholdingVersionResponse(
            UUID id,
            UUID ruleId,
            String name,
            int rate,
            boolean enabled,
            Instant effectiveFrom,
            UUID createdBy,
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
            UUID id,
            WithholdingTax tax,
            Instant createdAt,
            UUID createdBy,
            ActorKind createdByKind,
            WithholdingVersionResponse current,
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

    /** A version of a release delay, in seconds: the default when {@code walletId} is empty, an exception otherwise. */
    public record ReleaseDelayResponse(
            UUID id,
            UUID walletId,
            boolean enabled,
            Integer delaySeconds,
            Instant effectiveFrom,
            UUID createdBy,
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
            UUID id,
            String legalName,
            String nit,
            String address,
            String city,
            Instant effectiveFrom,
            UUID createdBy,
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
            int maxEnabled, int maxTotalRate, int enabledCount, int enabledRate, List<WithholdingRuleResponse> rules) {}

    /** Every price of the organization, each with the version in force and its history. */
    public record PricingResponse(
            Rail rail,
            HistoryResponse<FeeTariffResponse> fee,
            HistoryResponse<VatRateResponse> vat,
            WithholdingsResponse withholdings,
            HistoryResponse<ReleaseDelayResponse> release,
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
    public record EffectiveFeeResponse(String source, FeeTariffResponse tariff) {}

    public record EffectiveReleaseResponse(String source, ReleaseDelayResponse delay) {}

    public record MerchantFeeResponse(HistoryResponse<FeeTariffResponse> exception, EffectiveFeeResponse effective) {}

    public record MerchantReleaseResponse(
            HistoryResponse<ReleaseDelayResponse> exception, EffectiveReleaseResponse effective) {}

    /** A merchant's exceptions, each with its history, and what applies to it now. */
    public record MerchantPricingResponse(UUID walletId, MerchantFeeResponse fee, MerchantReleaseResponse release) {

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

    public record SummaryAgentResponse(String legalName, String nit, String address, String city) {}

    /**
     * The merchant's document on its withholding summary: whole to whoever holds {@code personal.data.view}, since a
     * certificate must name it, and masked to everyone else (ADR 180).
     */
    public record SummaryDocumentResponse(DocumentType type, String number) {}

    public record SummaryMerchantResponse(UUID walletId, String name, SummaryDocumentResponse document) {}

    /**
     * One rule at one rate: how many payments it was applied to, their amounts (the base) and what it withheld.
     * {@code concept} is the rule's name as it was applied.
     */
    public record SummaryLineResponse(
            UUID ruleId, WithholdingTax tax, String concept, int rate, long payments, long base, long withheld) {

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
            int year,
            String city,
            SummaryAgentResponse agent,
            SummaryMerchantResponse merchant,
            String currency,
            String paymentConcept,
            long payments,
            long totalBase,
            long totalWithheld,
            List<SummaryLineResponse> lines,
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
