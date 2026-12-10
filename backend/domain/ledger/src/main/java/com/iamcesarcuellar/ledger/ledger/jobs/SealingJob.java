package com.iamcesarcuellar.ledger.ledger.jobs;

import com.iamcesarcuellar.ledger.common.ids.Actors;
import com.iamcesarcuellar.ledger.common.jobs.JobRuns;
import com.iamcesarcuellar.ledger.ledger.Seals;
import com.iamcesarcuellar.ledger.ledger.Seals.Waiting;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Seals, every interval ({@code ledger.seals.sealing.interval}), the organizations that have entries waiting for a seal,
 * in seals of at most the configured size, as the system actor (ADR 48, 106). Without new entries no seal is made. It
 * measures what still waits and since when: gauges {@code ledger.seals.entries.waiting} and
 * {@code ledger.seals.entries.waiting.oldest.age}. Several workers may run it at once: each organization's chain head is
 * locked by whoever seals it.
 */
class SealingJob {

    private static final Logger log = LoggerFactory.getLogger(SealingJob.class);

    private final Seals seals;
    private final JobRuns runs;
    private final Clock clock;
    private final AtomicLong waitingEntries = new AtomicLong();
    private final AtomicReference<Instant> oldestWaiting = new AtomicReference<>();

    SealingJob(Seals seals, JobRuns runs, MeterRegistry meters, Clock clock) {
        this.runs = runs;
        this.seals = seals;
        this.clock = clock;
        Gauge.builder("ledger.seals.entries.waiting", waitingEntries, AtomicLong::get)
                .description("Entries that wait for a seal, over every organization, as the sealing job last measured")
                .register(meters);
        Gauge.builder("ledger.seals.entries.waiting.oldest.age", this, SealingJob::oldestAgeSeconds)
                .description("Age of the oldest entry that waits for a seal; it keeps growing if sealing stops")
                .baseUnit("seconds")
                .register(meters);
    }

    @Scheduled(
            initialDelayString = "${ledger.seals.sealing.initial-delay:PT20S}",
            fixedDelayString = "${ledger.seals.sealing.interval:PT10S}")
    void sealWaiting() {
        RuntimeException firstFailure = null;
        try {
            for (UUID organizationId : seals.organizationsWaiting()) {
                try {
                    seals.sealPending(organizationId, Actors.SYSTEM);
                } catch (RuntimeException failed) {
                    // One organization at a time: the others are still sealed, and this one is tried again at the next
                    // run. The run counts as failed, so that the system's health shows it (ADR 116).
                    log.warn(
                            "Sealing organization {} failed; it is tried again at the next run: {}",
                            organizationId,
                            failed.toString());
                    if (firstFailure == null) {
                        firstFailure = failed;
                    }
                }
            }
            Waiting waiting = seals.waitingEverywhere();
            waitingEntries.set(waiting.entries());
            oldestWaiting.set(waiting.oldestRecordedAt());
        } catch (RuntimeException failed) {
            runs.failed(LedgerJobsHealth.SEALING, failed);
            throw failed;
        }
        if (firstFailure == null) {
            runs.succeeded(LedgerJobsHealth.SEALING);
        } else {
            runs.failed(LedgerJobsHealth.SEALING, firstFailure);
        }
    }

    private double oldestAgeSeconds() {
        Instant oldest = oldestWaiting.get();
        return oldest == null
                ? 0
                : Math.max(0, Duration.between(oldest, clock.instant()).toMillis() / 1000.0);
    }
}
