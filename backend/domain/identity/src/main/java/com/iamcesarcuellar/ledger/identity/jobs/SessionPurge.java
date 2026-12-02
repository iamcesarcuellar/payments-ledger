package com.iamcesarcuellar.ledger.identity.jobs;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Deletes, in batches, the sessions that expired or were revoked longer ago than the retention (ADR 136). It runs in the
 * worker, which owns the expiries, in explicit SQL: an expired or revoked session is refused whether or not this has
 * deleted it yet, so deleting it changes no answer.
 */
public class SessionPurge {

    private static final Logger log = LoggerFactory.getLogger(SessionPurge.class);
    private static final int BATCH_SIZE = 1000;

    private final JdbcClient jdbc;
    private final ObservationRegistry observations;
    private final Clock clock;
    private final Duration retention;
    private final Counter purged;

    public SessionPurge(
            JdbcClient jdbc, ObservationRegistry observations, MeterRegistry meters, Clock clock, Duration retention) {
        this.jdbc = jdbc;
        this.observations = observations;
        this.clock = clock;
        this.retention = retention;
        this.purged = Counter.builder("ledger.identity.sessions.purged")
                .description("Expired or revoked sessions deleted by the worker")
                .register(meters);
    }

    @Scheduled(
            initialDelayString = "${ledger.identity.sessions.purge.initial-delay:PT2M}",
            fixedDelayString = "${ledger.identity.sessions.purge.interval:PT1H}")
    public void purge() {
        Observation.createNotStarted("ledger.identity.sessions.purge", observations)
                .contextualName("purge sessions")
                .observe(() -> {
                    Instant before = clock.instant().minus(retention);
                    int total = 0;
                    int deleted;
                    do {
                        deleted = jdbc.sql("""
                                        DELETE FROM identity.sessions WHERE id IN (
                                            SELECT id FROM identity.sessions
                                            WHERE expires_at < :before OR revoked_at < :before
                                            LIMIT :batch)""")
                                .param("before", before.atOffset(ZoneOffset.UTC))
                                .param("batch", BATCH_SIZE)
                                .update();
                        total += deleted;
                    } while (deleted == BATCH_SIZE);
                    if (total > 0) {
                        purged.increment(total);
                        log.info("Deleted {} expired or revoked sessions", total);
                    }
                    // Counts of sign-ins and registrations untouched for as long (ADR 155): a count older than its
                    // period is restarted by the next attempt anyway, so deleting it changes no answer.
                    int forgotten = jdbc.sql("""
                                    DELETE FROM identity.attempts
                                    WHERE last_at < :before AND wait_until < :now""")
                            .param("before", before.atOffset(ZoneOffset.UTC))
                            .param("now", clock.instant().atOffset(ZoneOffset.UTC))
                            .update();
                    if (forgotten > 0) {
                        log.info("Deleted {} old counts of sign-ins and registrations", forgotten);
                    }
                });
    }
}
