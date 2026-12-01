package com.iamcesarcuellar.ledger.ledger.jobs;

import com.iamcesarcuellar.ledger.ledger.Origin;
import com.iamcesarcuellar.ledger.ledger.internal.LedgerEvents;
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
 * any of them moves; then what each balance holds goes down and the holds are marked expired (ADR 44).
 * Until a hold is marked, its money stays held: a late run only keeps money apart longer, never spends it. The
 * holds of a release schedule (ADR 54) end here, on their date, like every other hold; expiries are counted by the
 * type of operation each hold comes from.
 */
class HoldExpirer {

    private final HoldExpiryRepository repository;
    private final LedgerEvents events;
    private final TransactionTemplate transactions;
    private final ObservationRegistry observations;
    private final MeterRegistry meters;
    private final Clock clock;
    private final int batchSize;
    private final AtomicLong waitingCount = new AtomicLong();
    private final AtomicReference<Instant> oldestWaiting = new AtomicReference<>();

    HoldExpirer(
            HoldExpiryRepository repository,
            LedgerEvents events,
            PlatformTransactionManager transactionManager,
            ObservationRegistry observations,
            MeterRegistry meters,
            Clock clock,
            int batchSize) {
        this.repository = repository;
        this.events = events;
        this.transactions = new TransactionTemplate(transactionManager);
        this.observations = observations;
        this.meters = meters;
        this.clock = clock;
        this.batchSize = batchSize;
        Gauge.builder("ledger.holds.expiry.pending", waitingCount, AtomicLong::get)
                .description("Active holds past their expiry that the worker had not expired yet when it last looked "
                        + "(counted up to one million)")
                .register(meters);
        Gauge.builder("ledger.holds.expiry.oldest.age", this, HoldExpirer::oldestAgeSeconds)
                .description(
                        "How long past its expiry the oldest of those holds was; it keeps growing if expiring stops")
                .baseUnit("seconds")
                .register(meters);
    }

    @Scheduled(
            initialDelayString = "${ledger.holds.expiry.initial-delay:PT5S}",
            fixedDelayString = "${ledger.holds.expiry.interval:PT5S}")
    void expireDue() {
        Observation.createNotStarted("ledger.holds.expire", observations)
                .contextualName("expire holds")
                .observe(() -> {
                    Waiting waiting = repository.waiting(clock.instant());
                    waitingCount.set(waiting.count());
                    oldestWaiting.set(waiting.oldest());
                    List<DueHold> batch;
                    do {
                        batch = expireBatch();
                        count(batch);
                    } while (batch.size() == batchSize);
                });
    }

    /** One transaction: take a batch, lock its balances in account order, return what it held, mark it expired. */
    private List<DueHold> expireBatch() {
        List<DueHold> expired = transactions.execute(status -> {
            Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
            List<DueHold> due = repository.takeDue(now, batchSize);
            if (due.isEmpty()) {
                return due;
            }
            Map<UUID, Long> heldByAccount = new TreeMap<>();
            for (DueHold hold : due) {
                heldByAccount.merge(hold.accountId(), hold.amount(), Math::addExact);
            }
            repository.lockBalances(heldByAccount.keySet());
            heldByAccount.forEach((accountId, amount) -> repository.release(accountId, amount, now));
            repository.markExpired(due.stream().map(DueHold::id).toList(), now);
            // One event per hold, in this transaction and under the balances' locks (ADR 71, 74).
            for (DueHold hold : due) {
                events.expired(
                        hold.id(),
                        hold.organizationId(),
                        hold.accountId(),
                        hold.amount(),
                        hold.currency(),
                        hold.createdAt(),
                        hold.expiresAt(),
                        hold.originType() == null ? null : new Origin(hold.originType(), hold.originId()),
                        now);
            }
            return due;
        });
        return expired == null ? List.of() : expired;
    }

    /** Counted under the same name and tags as captures and releases: outcome, and the type of operation (or none). */
    private void count(List<DueHold> expired) {
        Map<String, Integer> byOrigin = new TreeMap<>();
        for (DueHold hold : expired) {
            byOrigin.merge(hold.originType() == null ? "none" : hold.originType(), 1, Integer::sum);
        }
        byOrigin.forEach((origin, count) -> Counter.builder("ledger.holds.resolved")
                .description("Holds resolved, by outcome (captured, released or expired) and by the type of operation "
                        + "they come from: a release schedule's holds come from an incoming_payment")
                .tag("outcome", "expired")
                .tag("origin", origin)
                .register(meters)
                .increment(count));
    }

    private double oldestAgeSeconds() {
        Instant oldest = oldestWaiting.get();
        return oldest == null
                ? 0
                : Math.max(0, Duration.between(oldest, clock.instant()).toMillis() / 1000.0);
    }
}
