package com.iamcesarcuellar.ledger.ledger.jobs;

import com.iamcesarcuellar.ledger.ledger.jobs.FoldingRepository.FoldedTotal;
import com.iamcesarcuellar.ledger.ledger.jobs.FoldingRepository.Pending;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Folds the pending deltas of the balances that entries do not update in place (ADR 22). Each run takes
 * batches until none is left. Several workers may fold at once: batches are taken with
 * {@code FOR UPDATE SKIP LOCKED}, and balances are updated in account order. Reads are exact whether or
 * not this runs, since they add what is still pending.
 *
 * <p>One account never stops the others (ADR 132): when a batch's total would take an account past the turnover limit
 * (which only entries that raced each other at the limit, or arrived while folding was stopped, can leave), that
 * account's deltas stay pending, its folding is stopped for good, and the batch folds every other account.
 */
class BalanceFolder {

    private static final Logger log = LoggerFactory.getLogger(BalanceFolder.class);

    /** What one batch took and what it folded of it. */
    private record Batch(int taken, int folded) {}

    private final FoldingRepository folding;
    private final TransactionTemplate transactions;
    private final ObservationRegistry observations;
    private final Clock clock;
    private final int batchSize;
    private final Counter folded;
    private final AtomicLong pendingCount = new AtomicLong();
    private final AtomicLong stoppedCount = new AtomicLong();
    private final AtomicReference<Instant> oldestPending = new AtomicReference<>();

    BalanceFolder(
            FoldingRepository folding,
            PlatformTransactionManager transactionManager,
            ObservationRegistry observations,
            MeterRegistry meters,
            Clock clock,
            int batchSize) {
        this.folding = folding;
        this.transactions = new TransactionTemplate(transactionManager);
        this.observations = observations;
        this.clock = clock;
        this.batchSize = batchSize;
        this.folded = Counter.builder("ledger.balances.deltas.folded")
                .description("Balance deltas folded into their balances")
                .register(meters);
        Gauge.builder("ledger.balances.deltas.pending", pendingCount, AtomicLong::get)
                .description("Balance deltas waiting to be folded (counted up to one million)")
                .register(meters);
        Gauge.builder("ledger.balances.deltas.oldest.age", this, BalanceFolder::oldestAgeSeconds)
                .description("Age of the oldest balance delta waiting to be folded; it keeps growing if folding stops")
                .baseUnit("seconds")
                .register(meters);
        Gauge.builder("ledger.balances.folding.stopped", stoppedCount, AtomicLong::get)
                .description(
                        "Accounts whose folding stopped because their pending deltas would pass the turnover limit")
                .register(meters);
    }

    @Scheduled(
            initialDelayString = "${ledger.balances.folding.initial-delay:PT5S}",
            fixedDelayString = "${ledger.balances.folding.interval:PT1S}")
    void foldPending() {
        Observation.createNotStarted("ledger.balances.fold", observations)
                .contextualName("fold balance deltas")
                .observe(() -> {
                    Batch batch;
                    do {
                        batch = foldBatch();
                        folded.increment(batch.folded());
                    } while (batch.taken() == batchSize);
                    Pending pending = folding.pending();
                    pendingCount.set(pending.count());
                    oldestPending.set(pending.oldest());
                    stoppedCount.set(pending.stopped());
                });
    }

    /**
     * One transaction: take a batch, add what fits to its balances in account order, stop the folding of an account
     * whose total does not fit, and commit it all together.
     */
    private Batch foldBatch() {
        Batch batch = transactions.execute(status -> {
            List<FoldedTotal> totals = folding.takeBatch(batchSize);
            Instant now = clock.instant();
            int taken = 0;
            int done = 0;
            for (FoldedTotal total : totals) {
                taken += total.deltas();
                if (total.fits()) {
                    folding.add(total, now);
                    done += total.deltas();
                } else if (folding.stop(total.accountId(), now)) {
                    log.warn(
                            "The pending deltas of account {} would take it past the turnover limit: they stay pending,"
                                    + " its folding is stopped and it takes no more entries",
                            total.accountId());
                }
            }
            return new Batch(taken, done);
        });
        return batch == null ? new Batch(0, 0) : batch;
    }

    private double oldestAgeSeconds() {
        Instant oldest = oldestPending.get();
        return oldest == null
                ? 0
                : Math.max(0, Duration.between(oldest, clock.instant()).toMillis() / 1000.0);
    }
}
