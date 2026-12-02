package com.iamcesarcuellar.ledger.pricing.internal;

import com.iamcesarcuellar.ledger.pricing.Charge;
import com.iamcesarcuellar.ledger.pricing.ChargeSet;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Business counters of pricing, counted when their transaction commits: the charges written, by concept, and how much
 * they took (in minor units); the payments whose fee was cut to fit, or whose withholdings were; the charges undone by
 * returns; and the changes of prices, by setting. The durations are observations: {@code ledger.pricing.charge},
 * {@code ledger.pricing.undo} and {@code ledger.pricing.change}.
 */
@Component
public class PricingMetrics {

    private final MeterRegistry meters;

    public PricingMetrics(MeterRegistry meters) {
        this.meters = meters;
    }

    void charged(ChargeSet set, boolean feeReduced, boolean withholdingsCut) {
        afterCommit(() -> {
            for (Charge charge : set.charges()) {
                Counter.builder("ledger.pricing.charges.applied")
                        .description("Charges written on incoming payments, by concept (fee, vat, withholding)")
                        .tag("concept", charge.concept().code())
                        .register(meters)
                        .increment();
                Counter.builder("ledger.pricing.charges.amount")
                        .description("What the charges written on incoming payments took, in minor units, by concept")
                        .tag("concept", charge.concept().code())
                        .tag("currency", set.currency())
                        .register(meters)
                        .increment((double) charge.amount());
            }
            if (feeReduced) {
                Counter.builder("ledger.pricing.fee.reduced")
                        .description(
                                "Payments whose fee was cut so that, with its VAT, it fitted in what the withholdings left")
                        .register(meters)
                        .increment();
            }
            if (withholdingsCut) {
                Counter.builder("ledger.pricing.withholdings.cut")
                        .description("Payments whose withholdings did not fit in the amount and were cut in order")
                        .register(meters)
                        .increment();
            }
        });
    }

    void undone(ChargeSet set) {
        afterCommit(() -> {
            for (Charge charge : set.charges()) {
                Counter.builder("ledger.pricing.charges.undone")
                        .description("Charges undone by a completed return, by concept")
                        .tag("concept", charge.concept().code())
                        .register(meters)
                        .increment();
                Counter.builder("ledger.pricing.charges.undone.amount")
                        .description(
                                "What the charges undone by completed returns had taken, in minor units, by concept")
                        .tag("concept", charge.concept().code())
                        .tag("currency", set.currency())
                        .register(meters)
                        .increment((double) charge.amount());
            }
        });
    }

    /** A new version of a price: fee, merchant_fee, vat, withholding_rule, release, merchant_release or agent. */
    void changed(String setting) {
        afterCommit(() -> Counter.builder("ledger.pricing.changes")
                .description("New versions of prices, by setting")
                .tag("setting", setting)
                .register(meters)
                .increment());
    }

    private static void afterCommit(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            action.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }
}
