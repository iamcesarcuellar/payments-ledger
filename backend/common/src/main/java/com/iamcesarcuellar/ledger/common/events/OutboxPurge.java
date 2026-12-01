package com.iamcesarcuellar.ledger.common.events;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Deletes from the outbox the events published longer ago than the retention ({@code ledger.events.outbox.retention}),
 * in batches. Kafka keeps every fact for good (ADR 78); the outbox only needs an event until it is published, and a
 * while after that to answer questions about it. It runs in the worker, which owns the background jobs.
 */
public class OutboxPurge {

    private static final Logger log = LoggerFactory.getLogger(OutboxPurge.class);
    private static final int BATCH_SIZE = 1000;

    private final OutboxStore store;
    private final ObservationRegistry observations;
    private final Clock clock;
    private final Duration retention;
    private final Counter purged;

    public OutboxPurge(
            OutboxStore store,
            ObservationRegistry observations,
            MeterRegistry meters,
            Clock clock,
            Duration retention) {
        this.store = store;
        this.observations = observations;
        this.clock = clock;
        this.retention = retention;
        this.purged = Counter.builder("ledger.events.outbox.purged")
                .description("Published events deleted from the outbox after the retention")
                .register(meters);
    }

    @Scheduled(
            initialDelayString = "${ledger.events.outbox.purge.initial-delay:PT1M}",
            fixedDelayString = "${ledger.events.outbox.purge.interval:PT10M}")
    public void purge() {
        Observation.createNotStarted("ledger.events.outbox.purge", observations)
                .contextualName("purge published events")
                .observe(() -> {
                    int total = 0;
                    int deleted;
                    do {
                        deleted = store.purgePublished(clock.instant().minus(retention), BATCH_SIZE);
                        total += deleted;
                    } while (deleted == BATCH_SIZE);
                    if (total > 0) {
                        purged.increment(total);
                        log.info("Deleted {} events published more than {} ago from the outbox", total, retention);
                    }
                });
    }
}
