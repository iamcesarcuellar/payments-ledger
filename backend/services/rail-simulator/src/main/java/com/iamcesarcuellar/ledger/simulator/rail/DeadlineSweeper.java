package com.iamcesarcuellar.ledger.simulator.rail;

import java.time.Duration;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Ends the transfers whose processing was lost (a restart of the simulator, a thread that died): a pending
 * transfer some seconds past its deadline is rejected for time, AB06 when its order never went out in time and
 * AB05 when it did. The creditor learns it when it asks. Nothing settles after its deadline either way.
 */
@Component
public class DeadlineSweeper {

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
            String reason = overdue.deliveredAt() == null || !overdue.deliveredAt().isBefore(overdue.deadlineAt()) ? "AB06" : "AB05";
            if (transfers.reject(overdue.id(), reason)) {
                metrics.transferResolved("rejected", reason, Duration.between(overdue.acceptedAt(), overdue.deadlineAt()));
            }
        }
    }
}
