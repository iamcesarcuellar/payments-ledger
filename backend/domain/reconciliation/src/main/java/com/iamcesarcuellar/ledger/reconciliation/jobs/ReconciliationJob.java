package com.iamcesarcuellar.ledger.reconciliation.jobs;

import com.iamcesarcuellar.ledger.reconciliation.internal.MailboxService;
import com.iamcesarcuellar.ledger.reconciliation.internal.ReconciliationEngine;
import com.iamcesarcuellar.ledger.reconciliation.internal.ReconciliationMonitor;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Reads the rail's mailboxes every {@code ledger.reconciliation.jobs.mailbox-interval}, and every
 * {@code ledger.reconciliation.jobs.interval} reconciles what is ready and, every so often, measures what waits and what
 * nothing explains. Each step goes on even when another fails, and the next run takes up whatever was left.
 */
class ReconciliationJob {

    private static final Logger log = LoggerFactory.getLogger(ReconciliationJob.class);

    private final MailboxService mailbox;
    private final ReconciliationEngine engine;
    private final ReconciliationMonitor monitor;
    private final ObservationRegistry observations;
    private final Clock clock;
    private final Duration measureInterval;
    private volatile Instant measuredAt = Instant.EPOCH;

    ReconciliationJob(
            MailboxService mailbox,
            ReconciliationEngine engine,
            ReconciliationMonitor monitor,
            ObservationRegistry observations,
            Clock clock,
            @Value("${ledger.reconciliation.jobs.measure-interval:PT10S}") Duration measureInterval) {
        this.mailbox = mailbox;
        this.engine = engine;
        this.monitor = monitor;
        this.observations = observations;
        this.clock = clock;
        this.measureInterval = measureInterval;
    }

    @Scheduled(
            initialDelayString = "${ledger.reconciliation.jobs.initial-delay:PT20S}",
            fixedDelayString = "${ledger.reconciliation.jobs.mailbox-interval:PT30S}")
    void readMailboxes() {
        Observation.createNotStarted("ledger.reconciliation.mailboxes", observations)
                .contextualName("read the rail's mailboxes")
                .observe(() -> step("read the mailboxes", mailbox::pollAll));
    }

    @Scheduled(
            initialDelayString = "${ledger.reconciliation.jobs.initial-delay:PT20S}",
            fixedDelayString = "${ledger.reconciliation.jobs.interval:PT2S}")
    void reconcile() {
        step("reconcile", engine::runAll);
        Instant now = clock.instant();
        if (Duration.between(measuredAt, now).compareTo(measureInterval) >= 0) {
            measuredAt = now;
            step("measure", monitor::measure);
        }
    }

    private static void step(String name, Runnable work) {
        try {
            work.run();
        } catch (RuntimeException failed) {
            log.warn("Reconciliation could not {} this time: {}", name, failed.getMessage());
        }
    }
}
