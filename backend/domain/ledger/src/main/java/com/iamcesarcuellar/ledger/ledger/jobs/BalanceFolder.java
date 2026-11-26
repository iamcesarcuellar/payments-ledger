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
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Folds the pending deltas of the balances that entries do not update in place (ADR 22). Each run takes
 * batches until none is left. Several workers may fold at once: batches are taken with
 * {@code FOR UPDATE SKIP LOCKED}, and balances are updated in account order. Reads are exact whether or
 * not this runs, since they add what is still pending.
 */
class BalanceFolder {

    private final FoldingRepository folding;
    private final TransactionTemplate transactions;
    private final ObservationRegistry observations;
    private final Clock clock;
    private final int batchSize;
    private final Counter folded;
    private final AtomicLong pendingCount = new AtomicLong();
    private final AtomicReference<Instant> oldestPending = new AtomicReference<>();

    BalanceFolder(FoldingRepository folding, PlatformTransactionManager transactionManager, ObservationRegistry observations,
            MeterRegistry meters, Clock clock, int batchSize) {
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
    }

    @Scheduled(initialDelayString = "${ledger.balances.folding.initial-delay:PT5S}",
            fixedDelayString = "${ledger.balances.folding.interval:PT1S}")
    void foldPending() {
        Observation.createNotStarted("ledger.balances.fold", observations)
                .contextualName("fold balance deltas")
                .observe(() -> {
                    int batch;
                    do {
                        batch = foldBatch();
                        folded.increment(batch);
                    } while (batch == batchSize);
                    Pending pending = folding.pending();
                    pendingCount.set(pending.count());
                    oldestPending.set(pending.oldest());
                });
    }

    /** One transaction: take a batch, add it to its balances in account order, and commit both together. */
    private int foldBatch() {
        Integer deltas = transactions.execute(status -> {
            List<FoldedTotal> totals = folding.takeBatch(batchSize);
            Instant now = clock.instant();
            int count = 0;
            for (FoldedTotal total : totals) {
                folding.add(total, now);
                count += total.deltas();
            }
            return count;
        });
        return deltas == null ? 0 : deltas;
    }

    private double oldestAgeSeconds() {
        Instant oldest = oldestPending.get();
        return oldest == null ? 0 : Math.max(0, Duration.between(oldest, clock.instant()).toMillis() / 1000.0);
    }
}
