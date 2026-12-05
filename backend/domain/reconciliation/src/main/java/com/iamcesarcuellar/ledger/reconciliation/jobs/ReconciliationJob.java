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

    /**
     * A run that could not read some organization's mailbox ends with that error in its observation, and so the system's
     * health counts it as failed (ADR 116, 220): the rail did not answer, or the reading failed. The other mailboxes are
     * read all the same, and the next run reads every one again.
     */
    @Scheduled(
            initialDelayString = "${ledger.reconciliation.jobs.initial-delay:PT20S}",
            fixedDelayString = "${ledger.reconciliation.jobs.mailbox-interval:PT30S}")
    void readMailboxes() {
        Observation reading = Observation.createNotStarted("ledger.reconciliation.mailboxes", observations)
                .contextualName("read the rail's mailboxes");
        try {
            reading.observe(() -> {
                int unread = mailbox.pollAll();
                if (unread > 0) {
                    reading.error(new MailboxesUnread(unread));
                }
            });
        } catch (RuntimeException failed) {
            // The observation already ended with this error.
            log.warn("Reconciliation could not read the mailboxes this time: {}", failed.getMessage());
        }
    }

    /** Some mailbox of the rail was not read in a run; the system's health shows a failed run by this kind. */
    static final class MailboxesUnread extends RuntimeException {

        private static final long serialVersionUID = 1L;

        MailboxesUnread(int unread) {
            super(unread + (unread == 1 ? " mailbox of the rail was" : " mailboxes of the rail were") + " not read");
        }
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
