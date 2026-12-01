package com.iamcesarcuellar.ledger.simulator.rail;

import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Ends the transfers whose processing was lost (a restart of the simulator, a thread that died): a pending
 * transfer some seconds past its deadline is rejected for time, AB06 when its order never went out in time and
 * AB05 when it did. The creditor learns it when it asks. Nothing settles after its deadline either way. Each
 * transfer is ended on its own, as the worker's jobs take their items (ADR 138): one that fails is logged and left
 * for the next sweep, and the ones after it go on.
 */
@Component
public class DeadlineSweeper {

    private static final Logger log = LoggerFactory.getLogger(DeadlineSweeper.class);
    private static final long GRACE_MILLIS = 3_000;

    private final TransferRepository transfers;
    private final SimulatorMetrics metrics;

    public DeadlineSweeper(TransferRepository transfers, SimulatorMetrics metrics) {
        this.transfers = transfers;
        this.metrics = metrics;
    }

    @Scheduled(initialDelayString = "PT5S", fixedDelayString = "PT2S")
    void sweep() {
        for (Transfer overdue : transfers.overdue(GRACE_MILLIS, 100)) {
            try {
                end(overdue);
            } catch (RuntimeException failed) {
                log.error("Transfer {} could not be ended for time this sweep: {}", overdue.id(), failed.toString());
            }
        }
    }

    private void end(Transfer overdue) {
        String reason = overdue.deliveredAt() == null || !overdue.deliveredAt().isBefore(overdue.deadlineAt())
                ? "AB06"
                : "AB05";
        if (transfers.reject(overdue.id(), reason)) {
            metrics.transferResolved("rejected", reason, Duration.between(overdue.acceptedAt(), overdue.deadlineAt()));
        }
    }
}
