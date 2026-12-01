package com.iamcesarcuellar.ledger.common.invariants.jobs;

import com.iamcesarcuellar.ledger.common.invariants.InvariantEvaluator;
import com.iamcesarcuellar.ledger.common.invariants.InvariantEvaluator.Attempt;
import com.iamcesarcuellar.ledger.common.invariants.InvariantEvaluator.Busy;
import com.iamcesarcuellar.ledger.common.invariants.InvariantEvaluator.Trigger;
import com.iamcesarcuellar.ledger.common.invariants.InvariantStore;
import com.iamcesarcuellar.ledger.common.jobs.JobRuns;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Evaluates, every interval ({@code ledger.invariants.job.interval}), the invariants of the organizations with activity
 * since their last evaluation (an event of theirs in the outbox after what that evaluation covered), and those whose last
 * evaluation left a rule that fails or cannot be evaluated now, until every rule holds (ADR 115). Each evaluation reads
 * the organization's whole history, so an organization without new activity whose rules hold is left alone. It keeps the
 * gauge {@code ledger.invariants.failing} (organizations in which each rule fails now) up to date.
 */
public class InvariantJob {

    public static final String NAME = "invariant-evaluation";

    private static final Logger log = LoggerFactory.getLogger(InvariantJob.class);

    /** How far behind the newest position a run that covered everything looks again next time: commits come late. */
    private static final long SLACK = 1000;

    private final InvariantEvaluator evaluator;
    private final InvariantStore store;
    private final JobRuns runs;
    private final Map<String, AtomicLong> failing = new ConcurrentHashMap<>();
    private final Map<UUID, Instant> pending = new ConcurrentHashMap<>();
    private final MeterRegistry meters;
    private long watermark = -1;

    public InvariantJob(InvariantEvaluator evaluator, InvariantStore store, JobRuns runs, MeterRegistry meters) {
        this.evaluator = evaluator;
        this.store = store;
        this.runs = runs;
        this.meters = meters;
    }

    /** The organizations whose activity waits for an evaluation, each with the instant the job first saw it waiting. */
    public Map<UUID, Instant> pending() {
        return Map.copyOf(pending);
    }

    @Scheduled(
            initialDelayString = "${ledger.invariants.job.initial-delay:PT30S}",
            fixedDelayString = "${ledger.invariants.job.interval:PT30S}")
    public synchronized void evaluate() {
        try {
            if (watermark < 0) {
                watermark = Math.max(0, store.lowestCovered() - SLACK);
            }
            long newest = store.newestPosition();
            boolean covered = true;
            Map<UUID, Long> found = store.organizationsWithActivity(watermark);
            store.organizationsToEvaluateAgain().forEach(organization -> found.putIfAbsent(organization, 0L));
            Instant now = Instant.now();
            found.keySet().forEach(organization -> pending.putIfAbsent(organization, now));
            for (Map.Entry<UUID, Long> organization : found.entrySet()) {
                try {
                    Attempt attempt = evaluator.evaluate(organization.getKey(), Trigger.JOB);
                    if (attempt instanceof Busy) {
                        covered = false;
                    } else {
                        pending.remove(organization.getKey());
                    }
                } catch (RuntimeException failed) {
                    covered = false;
                    log.warn(
                            "The invariants of organization {} could not be evaluated; they are tried again at the next "
                                    + "run: {}",
                            organization.getKey(),
                            failed.toString());
                }
            }
            pending.keySet().retainAll(found.keySet());
            if (covered) {
                watermark = Math.max(0, newest - SLACK);
            }
            store.failingByInvariant()
                    .forEach((invariant, organizations) -> failing.computeIfAbsent(invariant, name -> {
                                AtomicLong value = new AtomicLong();
                                Gauge.builder("ledger.invariants.failing", value, AtomicLong::get)
                                        .description("Organizations in which the rule fails, by its last result")
                                        .tag("invariant", name)
                                        .register(meters);
                                return value;
                            })
                            .set(organizations));
            runs.succeeded(NAME);
        } catch (RuntimeException failed) {
            runs.failed(NAME, failed);
            log.warn("The invariants' job failed; it runs again at the next interval: {}", failed.toString());
        }
    }
}
