package com.iamcesarcuellar.ledger.common.idempotency;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Deletes expired idempotency keys in batches. It runs in the worker, which owns the expiries; a key
 * past its lifetime already counts as unused whether or not this job has deleted it yet.
 */
public class IdempotencyKeyPurge {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyKeyPurge.class);
    private static final int BATCH_SIZE = 1000;

    private final IdempotencyStore store;
    private final ObservationRegistry observations;
    private final Clock clock;
    private final Counter purged;

    public IdempotencyKeyPurge(
            IdempotencyStore store, ObservationRegistry observations, MeterRegistry meters, Clock clock) {
        this.store = store;
        this.observations = observations;
        this.clock = clock;
        this.purged = Counter.builder("ledger.idempotency.keys.purged")
                .description("Expired idempotency keys deleted by the worker")
                .register(meters);
    }

    @Scheduled(
            initialDelayString = "${ledger.idempotency.purge.initial-delay:PT1M}",
            fixedDelayString = "${ledger.idempotency.purge.interval:PT5M}")
    public void purge() {
        Observation.createNotStarted("ledger.idempotency.purge", observations)
                .contextualName("purge idempotency keys")
                .observe(() -> {
                    int total = 0;
                    int deleted;
                    do {
                        deleted = store.purgeExpired(clock.instant(), BATCH_SIZE);
                        total += deleted;
                    } while (deleted == BATCH_SIZE);
                    if (total > 0) {
                        purged.increment(total);
                        log.info("Deleted {} expired idempotency keys", total);
                    }
                });
    }
}
