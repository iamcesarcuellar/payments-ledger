package com.iamcesarcuellar.ledger.reconciliation.internal;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.stereotype.Component;

/**
 * Business metrics of reconciliation (ADR 96): files taken (stored, repeated, conflicting, rejected), lines matched,
 * differences opened and closed by type and by how, adjustments by account, the time from a file's arrival to its
 * reconciliation, and gauges of what waits: files, the age of the oldest open difference, and what nothing explains,
 * which must stay at zero. The gauges are measured by the worker.
 */
@Component
public class ReconciliationMetrics {

    private final MeterRegistry meters;
    private final Clock clock;
    private final AtomicBoolean gauges = new AtomicBoolean();
    private final AtomicLong waitingFiles = new AtomicLong();
    private final AtomicLong unexplained = new AtomicLong();
    private final AtomicLong unexplainedOrganizations = new AtomicLong();
    private final AtomicReference<Instant> oldestOpen = new AtomicReference<>();

    public ReconciliationMetrics(MeterRegistry meters, Clock clock) {
        this.meters = meters;
        this.clock = clock;
    }

    void fileTaken(String outcome) {
        Counter.builder("ledger.reconciliation.files")
                .description(
                        "Entries of the rail's mailbox taken, by outcome: stored, repeated, conflict; and files rejected")
                .tag("outcome", outcome)
                .register(meters)
                .increment();
    }

    void matched(int lines) {
        Counter.builder("ledger.reconciliation.lines.matched")
                .description("Lines of settlement files whose operation the ledger shows with the same amount")
                .register(meters)
                .increment(lines);
    }

    void differenceOpened(String type) {
        Counter.builder("ledger.reconciliation.differences.opened")
                .description("Differences opened, by type")
                .tag("type", type)
                .register(meters)
                .increment();
    }

    void differenceClosed(String type, String how) {
        Counter.builder("ledger.reconciliation.differences.closed")
                .description("Differences closed, by type and by how: adjusted, late or reversed")
                .tag("type", type)
                .tag("how", how)
                .register(meters)
                .increment();
    }

    void adjustment(String account, long amount) {
        Counter.builder("ledger.reconciliation.adjustments")
                .description("Adjusting entries recorded, by the account on the other side of the clearing account")
                .tag("account", account)
                .register(meters)
                .increment();
        Counter.builder("ledger.reconciliation.adjustments.amount")
                .description("What the adjusting entries moved, in minor units, by the account on the other side")
                .tag("account", account)
                .register(meters)
                .increment((double) amount);
    }

    void resolution(String outcome) {
        Counter.builder("ledger.reconciliation.resolutions")
                .description("Proposed adjustments by outcome: proposed, approved, rejected, withdrawn, cancelled")
                .tag("outcome", outcome)
                .register(meters)
                .increment();
    }

    void reconciledAfter(Duration wait) {
        Timer.builder("ledger.reconciliation.file.wait")
                .description("From a file's arrival to its reconciliation")
                .register(meters)
                .record(wait);
    }

    /** Keeps what the worker measured: files waiting, the oldest open difference, and what nothing explains. */
    void measured(long waiting, Instant oldestOpenDifference, long unexplainedAmount, long organizationsUnexplained) {
        if (gauges.compareAndSet(false, true)) {
            Gauge.builder("ledger.reconciliation.files.waiting", waitingFiles, AtomicLong::get)
                    .description(
                            "Settlement files kept and not reconciled yet: waiting for the one before, or for the consumer")
                    .register(meters);
            Gauge.builder("ledger.reconciliation.differences.oldest.age", this, ReconciliationMetrics::oldestAgeSeconds)
                    .description("How long the oldest open difference has been open; zero when none is")
                    .baseUnit("seconds")
                    .register(meters);
            Gauge.builder("ledger.reconciliation.unexplained", unexplained, AtomicLong::get)
                    .description(
                            "What the proof of balance does not explain, in minor units, added up in absolute value over "
                                    + "every organization; it must be zero, and anything else is a defect")
                    .register(meters);
            Gauge.builder("ledger.reconciliation.unexplained.organizations", unexplainedOrganizations, AtomicLong::get)
                    .description("Organizations whose proof of balance does not hold")
                    .register(meters);
        }
        waitingFiles.set(waiting);
        oldestOpen.set(oldestOpenDifference);
        unexplained.set(unexplainedAmount);
        unexplainedOrganizations.set(organizationsUnexplained);
    }

    private double oldestAgeSeconds() {
        Instant oldest = oldestOpen.get();
        return oldest == null
                ? 0
                : Math.max(0, Duration.between(oldest, clock.instant()).toMillis() / 1000.0);
    }
}
