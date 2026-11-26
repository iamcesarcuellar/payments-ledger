package com.iamcesarcuellar.ledger.ledger.jobs;

import com.iamcesarcuellar.ledger.ledger.jobs.HoldExpiryRepository.DueHold;
import com.iamcesarcuellar.ledger.ledger.jobs.HoldExpiryRepository.Waiting;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Expires the active holds whose expiry has come and returns what they held (ADR 30). Each run first counts
 * the holds waiting for it, then takes batches until none is left. A batch is one transaction: the holds,
 * locked with {@code FOR UPDATE SKIP LOCKED}; then the balances of their accounts, in account order, before
 * any of them moves; then what each balance holds goes down and the holds are marked expired (ADR 31).
 * Until a hold is marked, its money stays held: a late run only keeps money apart longer, never spends it.
 */
class HoldExpirer {

    private final HoldExpiryRepository repository;
    private final TransactionTemplate transactions;
    private final ObservationRegistry observations;
    private final Clock clock;
    private final int batchSize;
    private final Counter expired;
    private final AtomicLong waitingCount = new AtomicLong();
    private final AtomicReference<Instant> oldestWaiting = new AtomicReference<>();

    HoldExpirer(HoldExpiryRepository repository, PlatformTransactionManager transactionManager,
            ObservationRegistry observations, MeterRegistry meters, Clock clock, int batchSize) {
        this.repository = repository;
        this.transactions = new TransactionTemplate(transactionManager);
        this.observations = observations;
        this.clock = clock;
        this.batchSize = batchSize;
        this.expired = Counter.builder("ledger.holds.resolved")
                .description("Holds resolved, by outcome: captured, released or expired")
                .tag("outcome", "expired")
                .register(meters);
        Gauge.builder("ledger.holds.expiry.pending", waitingCount, AtomicLong::get)
                .description("Active holds past their expiry that the worker had not expired yet when it last looked "
                        + "(counted up to one million)")
                .register(meters);
        Gauge.builder("ledger.holds.expiry.oldest.age", this, HoldExpirer::oldestAgeSeconds)
                .description("How long past its expiry the oldest of those holds was; it keeps growing if expiring stops")
                .baseUnit("seconds")
                .register(meters);
    }

    @Scheduled(initialDelayString = "${ledger.holds.expiry.initial-delay:PT5S}",
            fixedDelayString = "${ledger.holds.expiry.interval:PT5S}")
    void expireDue() {
        Observation.createNotStarted("ledger.holds.expire", observations)
                .contextualName("expire holds")
                .observe(() -> {
                    Waiting waiting = repository.waiting(clock.instant());
                    waitingCount.set(waiting.count());
                    oldestWaiting.set(waiting.oldest());
                    int batch;
                    do {
                        batch = expireBatch();
                        expired.increment(batch);
                    } while (batch == batchSize);
                });
    }

    /** One transaction: take a batch, lock its balances in account order, return what it held, mark it expired. */
    private int expireBatch() {
        Integer count = transactions.execute(status -> {
            Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
            List<DueHold> due = repository.takeDue(now, batchSize);
            if (due.isEmpty()) {
                return 0;
            }
            Map<UUID, Long> heldByAccount = new TreeMap<>();
            for (DueHold hold : due) {
                heldByAccount.merge(hold.accountId(), hold.amount(), Math::addExact);
            }
            repository.lockBalances(heldByAccount.keySet());
            heldByAccount.forEach((accountId, amount) -> repository.release(accountId, amount, now));
            repository.markExpired(due.stream().map(DueHold::id).toList(), now);
            return due.size();
        });
        return count == null ? 0 : count;
    }

    private double oldestAgeSeconds() {
        Instant oldest = oldestWaiting.get();
        return oldest == null ? 0 : Math.max(0, Duration.between(oldest, clock.instant()).toMillis() / 1000.0);
    }
}
