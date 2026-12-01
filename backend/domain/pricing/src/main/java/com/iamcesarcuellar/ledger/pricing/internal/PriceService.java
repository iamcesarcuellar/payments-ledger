package com.iamcesarcuellar.ledger.pricing.internal;

import com.iamcesarcuellar.ledger.accounts.AccountsProblems;
import com.iamcesarcuellar.ledger.accounts.DocumentType;
import com.iamcesarcuellar.ledger.accounts.HolderDocument;
import com.iamcesarcuellar.ledger.accounts.HolderKind;
import com.iamcesarcuellar.ledger.accounts.WalletDirectory;
import com.iamcesarcuellar.ledger.accounts.WalletSummary;
import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.common.problem.InvalidField;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.pricing.PricingLimits;
import com.iamcesarcuellar.ledger.pricing.PricingProblems;
import com.iamcesarcuellar.ledger.pricing.Rail;
import com.iamcesarcuellar.ledger.pricing.WithholdingTax;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The prices of the active organization, as the API offers them: each one with the version in force and its history,
 * and each change as a new version (ADR 49). A change takes the organization's price lock exclusively before it reads
 * or writes anything, so changes run one at a time and never between the reading and the commit of a payment's
 * charges; it takes effect at the instant after the lock, strictly after the organization's previous change.
 */
@Service
public class PriceService {

    /** Where what applies to a merchant comes from: its own exception, the organization's default, or nothing. */
    public enum Source {
        MERCHANT,
        ORGANIZATION,
        NONE
    }

    /** A history: the version in force (the latest; empty when there was never one) and every version, newest first. */
    public record History<T>(T current, List<T> versions) {

        static <T> History<T> of(List<T> newestFirst) {
            return new History<>(newestFirst.isEmpty() ? null : newestFirst.getFirst(), List.copyOf(newestFirst));
        }
    }

    /** A withholding rule with the version in force and its history. */
    public record RuleView(WithholdingRule rule, WithholdingVersion current, List<WithholdingVersion> versions) {}

    /** Every price of the organization; {@code rules} oldest first, the order withholdings are cut in. */
    public record PricingView(
            Rail rail,
            History<FeeTariff> fee,
            History<VatRate> vat,
            List<RuleView> rules,
            int enabledCount,
            int enabledRate,
            History<ReleaseDelay> release,
            History<WithholdingAgent> agent) {}

    /** A merchant's exceptions, and what applies to it now and where it comes from. */
    public record MerchantView(
            UUID walletId,
            History<FeeTariff> feeException,
            Source feeSource,
            FeeTariff fee,
            History<ReleaseDelay> releaseException,
            Source releaseSource,
            ReleaseDelay release) {}

    /** A new version of a fee: the tariff, or the end of it when not {@code enabled}. */
    public record FeeChange(boolean enabled, Integer rate, Long fixedAmount, Long minimumAmount, Long maximumAmount) {}

    private final PriceRepository prices;
    private final WalletDirectory wallets;
    private final PricingMetrics metrics;
    private final ObservationRegistry observations;
    private final Clock clock;

    public PriceService(
            PriceRepository prices,
            WalletDirectory wallets,
            PricingMetrics metrics,
            ObservationRegistry observations,
            Clock clock) {
        this.prices = prices;
        this.wallets = wallets;
        this.metrics = metrics;
        this.observations = observations;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PricingView view(ActiveOrganization active) {
        active.require(Permission.PRICING_VIEW);
        UUID organizationId = active.organizationId();
        List<RuleView> rules = rules(organizationId);
        int enabledCount = 0;
        int enabledRate = 0;
        for (RuleView rule : rules) {
            if (rule.current().enabled()) {
                enabledCount++;
                enabledRate += rule.current().rate();
            }
        }
        return new PricingView(
                Rail.INSTANT,
                History.of(prices.fees(organizationId, Rail.INSTANT, null)),
                History.of(prices.vats(organizationId)),
                rules,
                enabledCount,
                enabledRate,
                History.of(prices.releases(organizationId, null)),
                History.of(prices.agents(organizationId)));
    }

    @Transactional(readOnly = true)
    public MerchantView merchant(ActiveOrganization active, UUID walletId) {
        active.require(Permission.PRICING_VIEW);
        UUID organizationId = active.organizationId();
        merchantWallet(organizationId, walletId);
        Instant now = clock.instant();
        History<FeeTariff> feeException = History.of(prices.fees(organizationId, Rail.INSTANT, walletId));
        FeeTariff fee = null;
        Source feeSource = Source.NONE;
        if (feeException.current() != null && feeException.current().enabled()) {
            fee = feeException.current();
            feeSource = Source.MERCHANT;
        } else {
            FeeTariff fallback = prices.feeAt(organizationId, Rail.INSTANT, null, now)
                    .filter(FeeTariff::enabled)
                    .orElse(null);
            if (fallback != null) {
                fee = fallback;
                feeSource = Source.ORGANIZATION;
            }
        }
        History<ReleaseDelay> releaseException = History.of(prices.releases(organizationId, walletId));
        ReleaseDelay release = null;
        Source releaseSource = Source.NONE;
        if (releaseException.current() != null && releaseException.current().enabled()) {
            release = releaseException.current();
            releaseSource = Source.MERCHANT;
        } else {
            ReleaseDelay fallback = prices.releaseAt(organizationId, null, now).orElse(null);
            if (fallback != null) {
                release = fallback;
                releaseSource = Source.ORGANIZATION;
            }
        }
        return new MerchantView(walletId, feeException, feeSource, fee, releaseException, releaseSource, release);
    }

    /** A new version of the organization's fee ({@code walletId} empty) or of a merchant's exception. */
    @Transactional
    public FeeTariff changeFee(ActiveOrganization active, UUID walletId, Rail rail, FeeChange change) {
        active.require(Permission.PRICING_MANAGE);
        UUID organizationId = active.organizationId();
        if (walletId != null) {
            merchantWallet(organizationId, walletId);
        }
        if (change.enabled()) {
            List<InvalidField> invalid = new ArrayList<>();
            if (change.rate() == null) {
                invalid.add(new InvalidField(
                        "#/rate", "NotNull", "A fee has a rate, in thousandths of a percent (0 for none)."));
            }
            if (change.fixedAmount() == null) {
                invalid.add(new InvalidField(
                        "#/fixedAmount", "NotNull", "A fee has a fixed part, in minor units (0 for none)."));
            }
            if (change.minimumAmount() != null
                    && change.maximumAmount() != null
                    && change.minimumAmount() > change.maximumAmount()) {
                invalid.add(new InvalidField(
                        "#/minimumAmount", "NotAboveMaximum", "The minimum is not above the maximum."));
            }
            if (!invalid.isEmpty()) {
                throw CommonProblems.invalidRequest(invalid);
            }
        }
        return changed(walletId == null ? "fee" : "merchant_fee", organizationId, at -> {
            FeeTariff fee = change.enabled()
                    ? new FeeTariff(
                            Ids.newId(at),
                            organizationId,
                            rail,
                            walletId,
                            true,
                            change.rate(),
                            change.fixedAmount(),
                            change.minimumAmount(),
                            change.maximumAmount(),
                            active.actorId(),
                            at)
                    : new FeeTariff(
                            Ids.newId(at),
                            organizationId,
                            rail,
                            walletId,
                            false,
                            null,
                            null,
                            null,
                            null,
                            active.actorId(),
                            at);
            prices.insertFee(fee);
            return fee;
        });
    }

    @Transactional
    public VatRate changeVat(ActiveOrganization active, int rate) {
        active.require(Permission.PRICING_MANAGE);
        UUID organizationId = active.organizationId();
        return changed("vat", organizationId, at -> {
            VatRate vat = new VatRate(Ids.newId(at), organizationId, rate, active.actorId(), at);
            prices.insertVat(vat);
            return vat;
        });
    }

    /**
     * A new version of the organization's release delay ({@code walletId} empty; always on) or of a merchant's
     * exception (off sends the merchant back to the default).
     */
    @Transactional
    public ReleaseDelay changeRelease(ActiveOrganization active, UUID walletId, boolean enabled, Integer delaySeconds) {
        active.require(Permission.PRICING_MANAGE);
        UUID organizationId = active.organizationId();
        if (walletId != null) {
            merchantWallet(organizationId, walletId);
        } else if (!enabled) {
            throw CommonProblems.invalidRequest(List.of(new InvalidField(
                    "#/enabled",
                    "AssertTrue",
                    "The organization's release delay is always on: set it to 0 for money available at once.")));
        }
        if (enabled) {
            if (delaySeconds == null) {
                throw CommonProblems.invalidRequest(List.of(new InvalidField(
                        "#/delaySeconds",
                        "NotNull",
                        "A release delay is a number of seconds (0 for money available at once).")));
            }
            long delay = delaySeconds;
            if (delay != 0
                    && (delay < PricingLimits.MIN_RELEASE_DELAY.toSeconds()
                            || delay > PricingLimits.MAX_RELEASE_DELAY.toSeconds())) {
                throw PricingProblems.releaseDelayOutOfRange();
            }
        }
        return changed(walletId == null ? "release" : "merchant_release", organizationId, at -> {
            ReleaseDelay release = new ReleaseDelay(
                    Ids.newId(at),
                    organizationId,
                    walletId,
                    enabled,
                    enabled ? delaySeconds : null,
                    active.actorId(),
                    at);
            prices.insertRelease(release);
            return release;
        });
    }

    /** A new version of the organization's details as withholding agent; the NIT's check digit is checked. */
    @Transactional
    public WithholdingAgent changeAgent(
            ActiveOrganization active, String legalName, String nit, String address, String city) {
        active.require(Permission.PRICING_MANAGE);
        UUID organizationId = active.organizationId();
        String number;
        try {
            number = HolderDocument.of(DocumentType.NIT, nit).number();
        } catch (com.iamcesarcuellar.ledger.common.problem.ApiProblem invalid) {
            throw invalid.with("pointer", "#/nit");
        }
        return changed("agent", organizationId, at -> {
            WithholdingAgent agent = new WithholdingAgent(
                    Ids.newId(at),
                    organizationId,
                    legalName.strip(),
                    number,
                    address.strip(),
                    city.strip(),
                    active.actorId(),
                    at);
            prices.insertAgent(agent);
            return agent;
        });
    }

    /** A new withholding rule with its first version. */
    @Transactional
    public RuleView createRule(ActiveOrganization active, WithholdingTax tax, String name, int rate, boolean enabled) {
        active.require(Permission.PRICING_MANAGE);
        UUID organizationId = active.organizationId();
        return changed("withholding_rule", organizationId, at -> {
            WithholdingRule rule = new WithholdingRule(Ids.newId(at), organizationId, tax, active.actorId(), at);
            checkRules(organizationId, null, rate, enabled, at);
            prices.insertRule(rule);
            WithholdingVersion version = new WithholdingVersion(
                    Ids.newId(at), organizationId, rule.id(), name.strip(), rate, enabled, active.actorId(), at);
            prices.insertRuleVersion(version);
            return new RuleView(rule, version, List.of(version));
        });
    }

    /** A new version of a withholding rule: its name, its rate, and whether it is on. */
    @Transactional
    public RuleView changeRule(ActiveOrganization active, UUID ruleId, String name, int rate, boolean enabled) {
        active.require(Permission.PRICING_MANAGE);
        UUID organizationId = active.organizationId();
        WithholdingRule rule =
                prices.rule(organizationId, ruleId).orElseThrow(PricingProblems::withholdingRuleNotFound);
        return changed("withholding_rule", organizationId, at -> {
            checkRules(organizationId, ruleId, rate, enabled, at);
            WithholdingVersion version = new WithholdingVersion(
                    Ids.newId(at), organizationId, ruleId, name.strip(), rate, enabled, active.actorId(), at);
            prices.insertRuleVersion(version);
            return rules(organizationId).stream()
                    .filter(view -> view.rule().id().equals(rule.id()))
                    .findFirst()
                    .orElseThrow();
        });
    }

    /**
     * The rules that would be on once {@code ruleId} (a new rule when empty) takes this version: a rule is switched on
     * only once the withholding agent's details exist, at most ten are on, and their rates add up to at most 100 %.
     * The database checks the same at commit.
     */
    private void checkRules(UUID organizationId, UUID ruleId, int rate, boolean enabled, Instant at) {
        if (enabled && prices.agentAt(organizationId, at).isEmpty()) {
            throw PricingProblems.withholdingAgentRequired();
        }
        int count = enabled ? 1 : 0;
        long total = enabled ? rate : 0;
        for (Map.Entry<UUID, WithholdingVersion> other :
                prices.rulesAt(organizationId, at).entrySet()) {
            if (!other.getKey().equals(ruleId) && other.getValue().enabled()) {
                count++;
                total += other.getValue().rate();
            }
        }
        if (enabled && count > PricingLimits.MAX_ENABLED_WITHHOLDINGS) {
            throw PricingProblems.tooManyWithholdingRules();
        }
        if (enabled && total > PricingLimits.MAX_TOTAL_WITHHOLDING_RATE) {
            throw PricingProblems.withholdingRatesExceedTotal(total);
        }
    }

    /** The organization's rules, oldest first, each with its history. */
    private List<RuleView> rules(UUID organizationId) {
        Map<UUID, List<WithholdingVersion>> byRule = new java.util.HashMap<>();
        for (WithholdingVersion version : prices.ruleVersions(organizationId)) {
            byRule.computeIfAbsent(version.ruleId(), id -> new ArrayList<>()).add(version);
        }
        List<RuleView> views = new ArrayList<>();
        for (WithholdingRule rule : prices.rules(organizationId)) {
            List<WithholdingVersion> versions = byRule.getOrDefault(rule.id(), List.of());
            if (!versions.isEmpty()) {
                views.add(new RuleView(rule, versions.getFirst(), List.copyOf(versions)));
            }
        }
        return views;
    }

    /** The wallet, which must be a merchant's: exceptions are for merchants only. */
    private WalletSummary merchantWallet(UUID organizationId, UUID walletId) {
        WalletSummary wallet = wallets.find(organizationId, walletId).orElseThrow(AccountsProblems::walletNotFound);
        if (wallet.holderKind() != HolderKind.MERCHANT) {
            throw PricingProblems.walletNotAMerchant(walletId);
        }
        return wallet;
    }

    /** What a change does once it holds the price lock: write its version at {@code at}. */
    private interface Change<T> {
        T write(Instant at);
    }

    /**
     * Runs a change under the organization's price lock, taken exclusively first (ADR 49), at the instant after the
     * lock and strictly after the organization's previous change, so that versions are ordered by instant.
     */
    private <T> T changed(String setting, UUID organizationId, Change<T> change) {
        Supplier<T> run = () -> {
            prices.lockExclusive(organizationId);
            Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
            Instant latest = prices.latestChange(organizationId).orElse(null);
            Instant at = latest == null || now.isAfter(latest) ? now : latest.plusMillis(1);
            T written = change.write(at);
            metrics.changed(setting);
            return written;
        };
        return Observation.createNotStarted("ledger.pricing.change", observations)
                .contextualName("change price")
                .lowCardinalityKeyValue("pricing.setting", setting)
                .observe(run);
    }
}
