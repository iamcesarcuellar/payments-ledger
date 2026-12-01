package com.iamcesarcuellar.ledger.pricing.internal;

import com.iamcesarcuellar.ledger.accounts.HolderKind;
import com.iamcesarcuellar.ledger.accounts.WalletDirectory;
import com.iamcesarcuellar.ledger.accounts.WalletSummary;
import com.iamcesarcuellar.ledger.pricing.Charge;
import com.iamcesarcuellar.ledger.pricing.ChargeConcept;
import com.iamcesarcuellar.ledger.pricing.ChargeSet;
import com.iamcesarcuellar.ledger.pricing.Charges;
import com.iamcesarcuellar.ledger.pricing.PaymentToCharge;
import com.iamcesarcuellar.ledger.pricing.WithholdingTax;
import com.iamcesarcuellar.ledger.pricing.internal.ChargeCalculator.Computed;
import com.iamcesarcuellar.ledger.pricing.internal.ChargeCalculator.Withholding;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Charges incoming payments: the {@link Charges} entry point. Pricing a merchant's payment is a handful of short
 * statements in the caller's transaction: the organization's price lock in shared mode (ADR 49), then the versions in
 * force at the instant after the lock, the calculation (ADR 51), and the insert of what was charged (ADR 50). A
 * customer's payment takes no lock: nothing it pays depends on a price.
 */
@Service
public class ChargingService implements Charges {

    private final PriceRepository prices;
    private final ChargeRepository charges;
    private final WalletDirectory wallets;
    private final PricingMetrics metrics;
    private final ObservationRegistry observations;
    private final Clock clock;

    public ChargingService(
            PriceRepository prices,
            ChargeRepository charges,
            WalletDirectory wallets,
            PricingMetrics metrics,
            ObservationRegistry observations,
            Clock clock) {
        this.prices = prices;
        this.charges = charges;
        this.wallets = wallets;
        this.metrics = metrics;
        this.observations = observations;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public ChargeSet charge(PaymentToCharge payment) {
        return Observation.createNotStarted("ledger.pricing.charge", observations)
                .contextualName("charge incoming payment")
                .observe(() -> {
                    WalletSummary wallet = wallets.find(payment.organizationId(), payment.walletId())
                            .orElseThrow(() -> new IllegalStateException("Payment " + payment.paymentId()
                                    + " is credited to a wallet its organization does not have"));
                    boolean merchant = wallet.holderKind() == HolderKind.MERCHANT;
                    if (merchant) {
                        prices.lockShared(payment.organizationId());
                    }
                    Instant at = instant(payment.notBefore());
                    ChargeSet set = merchant
                            ? merchant(payment, wallet, at)
                            : new ChargeSet(
                                    payment.paymentId(),
                                    payment.organizationId(),
                                    wallet.id(),
                                    wallet.holderKind(),
                                    payment.rail(),
                                    payment.amount(),
                                    payment.currency(),
                                    payment.amount(),
                                    at,
                                    Duration.ZERO,
                                    null,
                                    List.of(),
                                    null,
                                    null);
                    charges.insert(set);
                    return set;
                });
    }

    /** The prices in force at {@code at} for a merchant: its exceptions where they are on, the defaults otherwise. */
    private ChargeSet merchant(PaymentToCharge payment, WalletSummary wallet, Instant at) {
        UUID organizationId = payment.organizationId();
        // The merchant's exception replaces the default entirely while it is on; one that is off sends it back to the
        // default, and a default that is off (or none) means no fee.
        FeeTariff fee = prices.feeAt(organizationId, payment.rail(), wallet.id(), at)
                .filter(FeeTariff::enabled)
                .or(() -> prices.feeAt(organizationId, payment.rail(), null, at).filter(FeeTariff::enabled))
                .orElse(null);
        VatRate vat = fee == null ? null : prices.vatAt(organizationId, at).orElse(null);
        List<Withholding> withholdings = new ArrayList<>();
        Map<UUID, WithholdingVersion> versions = new HashMap<>();
        for (WithholdingVersion version : prices.rulesAt(organizationId, at).values()) {
            if (version.enabled()) {
                withholdings.add(new Withholding(version.ruleId(), version.id(), version.rate()));
                versions.put(version.id(), version);
            }
        }
        Map<UUID, WithholdingTax> taxes = new HashMap<>();
        if (!withholdings.isEmpty()) {
            prices.rules(organizationId).forEach(rule -> taxes.put(rule.id(), rule.tax()));
        }
        ReleaseDelay release = prices.releaseAt(organizationId, wallet.id(), at)
                .filter(ReleaseDelay::enabled)
                .or(() -> prices.releaseAt(organizationId, null, at))
                .orElse(null);

        ChargeCalculator.Result result = ChargeCalculator.compute(payment.amount(), fee, vat, withholdings);
        List<Charge> written = new ArrayList<>(result.charges().size());
        for (Computed computed : result.charges()) {
            boolean isFee = computed.concept() == ChargeConcept.FEE;
            WithholdingVersion version = versions.get(computed.versionId());
            written.add(new Charge(
                    written.size() + 1,
                    computed.concept(),
                    computed.ruleId() == null ? null : taxes.get(computed.ruleId()),
                    version == null ? null : version.name(),
                    computed.base(),
                    computed.rate(),
                    isFee ? fee.fixedAmount() : null,
                    isFee ? fee.minimumAmount() : null,
                    isFee ? fee.maximumAmount() : null,
                    computed.calculated(),
                    computed.amount(),
                    computed.versionId(),
                    computed.ruleId()));
        }
        Duration delay = release == null || release.delaySeconds() == null
                ? Duration.ZERO
                : Duration.ofSeconds(release.delaySeconds());
        ChargeSet set = new ChargeSet(
                payment.paymentId(),
                organizationId,
                wallet.id(),
                wallet.holderKind(),
                payment.rail(),
                payment.amount(),
                payment.currency(),
                result.net(),
                at,
                delay,
                release == null ? null : release.id(),
                written,
                null,
                null);
        metrics.charged(set, result.feeReduced(), result.withholdingsCut());
        return set;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public ChargeSet undo(UUID organizationId, UUID paymentId, UUID undoneBy) {
        return Observation.createNotStarted("ledger.pricing.undo", observations)
                .contextualName("undo payment charges")
                .observe(() -> {
                    ChargeSet set = charges.lock(organizationId, paymentId)
                            .orElseThrow(() ->
                                    new IllegalStateException("Payment " + paymentId + " has no charges to undo"));
                    if (set.isUndone()) {
                        throw new IllegalStateException("The charges of payment " + paymentId + " were undone already");
                    }
                    Instant at = instant(set.creditedAt());
                    charges.markUndone(paymentId, at, undoneBy);
                    metrics.undone(set);
                    return new ChargeSet(
                            set.paymentId(),
                            set.organizationId(),
                            set.walletId(),
                            set.holderKind(),
                            set.rail(),
                            set.amount(),
                            set.currency(),
                            set.net(),
                            set.creditedAt(),
                            set.releaseDelay(),
                            set.releaseVersionId(),
                            set.charges(),
                            at,
                            undoneBy);
                });
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ChargeSet> find(UUID organizationId, UUID paymentId) {
        return charges.find(organizationId, paymentId);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, ChargeSet> find(UUID organizationId, Collection<UUID> paymentIds) {
        return charges.findAll(organizationId, paymentIds);
    }

    /** Now, to the millisecond, and never before {@code notBefore}. */
    private Instant instant(Instant notBefore) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        return notBefore != null && now.isBefore(notBefore) ? notBefore : now;
    }
}
