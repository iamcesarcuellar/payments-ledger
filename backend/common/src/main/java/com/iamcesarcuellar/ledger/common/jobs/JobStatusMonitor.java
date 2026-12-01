package com.iamcesarcuellar.ledger.common.jobs;

import com.iamcesarcuellar.ledger.common.jobs.JobStatusStore.JobStatus;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Measures, every few seconds, every background job of the worker (ADR 116): asks each what it has pending, in a short
 * read-only transaction of its own (no row is locked), adds when it last finished well and last failed, and keeps the
 * measurement with its instant. It runs in the worker only ({@code ledger.health.jobs.monitor.enabled}); when the worker
 * stops, the measurements stop growing newer, and the health says they are old.
 */
public class JobStatusMonitor {

    private static final Logger log = LoggerFactory.getLogger(JobStatusMonitor.class);

    private final List<MonitoredJob> jobs;
    private final JobRuns runs;
    private final JobStatusStore store;
    private final TransactionTemplate reads;
    private final TransactionTemplate writes;
    private final Clock clock;

    public JobStatusMonitor(
            List<MonitoredJob> jobs,
            JobRuns runs,
            JobStatusStore store,
            PlatformTransactionManager transactions,
            Clock clock) {
        this.jobs = List.copyOf(jobs);
        this.runs = runs;
        this.store = store;
        this.reads = new TransactionTemplate(transactions);
        this.reads.setReadOnly(true);
        this.reads.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.writes = new TransactionTemplate(transactions);
        this.writes.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.clock = clock;
    }

    @Scheduled(
            initialDelayString = "${ledger.health.jobs.monitor.initial-delay:PT5S}",
            fixedDelayString = "${ledger.health.jobs.monitor.interval:PT5S}")
    public void measure() {
        for (MonitoredJob job : jobs) {
            Instant now = clock.instant();
            try {
                MonitoredJob.Pending pending = reads.execute(status -> job.pending(now));
                JobRuns.Runs last = runs.of(job.name()).orElse(new JobRuns.Runs(null, null, null));
                JobStatus measured = new JobStatus(
                        job.name(),
                        job.enabled(),
                        last.lastSucceededAt(),
                        last.lastFailedAt(),
                        last.lastFailure(),
                        pending == null ? 0 : pending.count(),
                        pending == null || pending.count() == 0 ? null : pending.oldestAt(),
                        pending == null ? Map.of() : pending.details(),
                        now);
                writes.executeWithoutResult(status -> store.record(measured));
            } catch (RuntimeException failed) {
                log.warn("The background job {} could not be measured: {}", job.name(), failed.toString());
            }
        }
    }
}
