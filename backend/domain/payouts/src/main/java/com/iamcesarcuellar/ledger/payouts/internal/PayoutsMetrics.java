package com.iamcesarcuellar.ledger.payouts.internal;

import com.iamcesarcuellar.ledger.payouts.BankReason;
import com.iamcesarcuellar.ledger.payouts.Cutoff;
import com.iamcesarcuellar.ledger.payouts.PayoutStatus;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Business metrics of payouts. Steps count when their transaction commits. The worker measures, besides, what waits:
 * batches to send and to be answered, returns that wait for their payout to be paid, and what sits in 2300 and 2700
 * because of payouts.
 */
@Component
public class PayoutsMetrics {

    private final MeterRegistry meters;
    private final AtomicLong unsentBatches = new AtomicLong();
    private final AtomicLong unansweredBatches = new AtomicLong();
    private final AtomicLong waitingReturns = new AtomicLong();
    private final AtomicLong inTransitAmount = new AtomicLong();
    private final AtomicLong toReturnAmount = new AtomicLong();
    private final AtomicLong toReturnCount = new AtomicLong();

    public PayoutsMetrics(MeterRegistry meters) {
        this.meters = meters;
        Gauge.builder("ledger.payouts.batches.unsent", unsentBatches, AtomicLong::get)
                .description("Batches cut whose file the bank has not acknowledged yet")
                .register(meters);
        Gauge.builder("ledger.payouts.batches.unanswered", unansweredBatches, AtomicLong::get)
                .description("Batches sent that the bank has not answered whole yet")
                .register(meters);
        Gauge.builder("ledger.payouts.returns.waiting", waitingReturns, AtomicLong::get)
                .description("Returns from the bank that wait for their payout to be paid")
                .register(meters);
        Gauge.builder("ledger.payouts.in_transit.amount", inTransitAmount, AtomicLong::get)
                .description("What payouts not answered yet keep in 2300, in minor units of COP")
                .register(meters);
        Gauge.builder("ledger.payouts.to_return.amount", toReturnAmount, AtomicLong::get)
                .description("What rejected or returned payouts of closed wallets left in 2700, in minor units of COP")
                .register(meters);
        Gauge.builder("ledger.payouts.to_return.count", toReturnCount, AtomicLong::get)
                .description("Payouts whose money went to 2700 because their wallet was closed")
                .register(meters);
    }

    /** A payout that reached a step, with the bank's reason when it has one. */
    void step(PayoutStatus status, BankReason reason) {
        afterCommit(() -> Counter.builder("ledger.payouts.steps")
                .description("Payouts that reached each status, by the bank's reason when there is one")
                .tag("status", status.code())
                .tag("reason", reason == null ? "none" : reason.code())
                .register(meters)
                .increment());
    }

    /** How long a payout waited, from its request to the bank's answer (paid or rejected). */
    void answered(PayoutStatus outcome, Instant requestedAt, Instant now) {
        afterCommit(() -> Timer.builder("ledger.payouts.answer.duration")
                .description("From the request of a payout to the bank's answer, by outcome")
                .tag("outcome", outcome.code())
                .register(meters)
                .record(Duration.between(requestedAt, now).abs()));
    }

    void batchCut(Cutoff cutoff, int payouts, long amount) {
        afterCommit(() -> {
            DistributionSummary.builder("ledger.payouts.batch.size")
                    .description("Payouts per batch, by how the batch was cut")
                    .tag("cutoff", cutoff.code())
                    .register(meters)
                    .record(payouts);
            DistributionSummary.builder("ledger.payouts.batch.amount")
                    .description("What a batch adds up to, in minor units of COP")
                    .tag("cutoff", cutoff.code())
                    .register(meters)
                    .record((double) amount);
        });
    }

    /**
     * A file sent to the bank: acknowledged, refused, not answered, or failed with an error of the worker's own (the last
     * three are sent again).
     */
    public void fileSent(String outcome, int attempt) {
        Counter.builder("ledger.payouts.bank.files.sent")
                .description("Batch files sent to the bank, by outcome")
                .tag("outcome", outcome)
                .register(meters)
                .increment();
        if (attempt > 1) {
            Counter.builder("ledger.payouts.bank.files.retries")
                    .description("Batch files sent again after an earlier attempt got no acknowledgement")
                    .register(meters)
                    .increment();
        }
    }

    /** A file taken from the bank's outbox and how it ended: applied, repeated (a copy of an applied message) or unreadable. */
    void fileTaken(String type, String outcome) {
        afterCommit(() -> Counter.builder("ledger.payouts.bank.files.received")
                .description("Files taken from the bank's outbox, by type and outcome")
                .tag("type", type)
                .tag("outcome", outcome)
                .register(meters)
                .increment());
    }

    /** What one transaction of a bank file did: applied, repeated, contradictory, unknown or waiting. */
    void answer(String answer, String outcome) {
        afterCommit(() -> Counter.builder("ledger.payouts.bank.answers")
                .description("Transactions of the bank's files, by what the bank said and what it did here")
                .tag("answer", answer)
                .tag("outcome", outcome)
                .register(meters)
                .increment());
    }

    /** A status query to the bank, and whether it brought a report the bank had held back. */
    public void statusQueried(String state, boolean recovered) {
        Counter.builder("ledger.payouts.bank.status.queries")
                .description("Status queries the worker sent the bank about its batches, by answer")
                .tag("state", state)
                .register(meters)
                .increment();
        if (recovered) {
            Counter.builder("ledger.payouts.bank.reports.recovered")
                    .description("Status reports the bank published only when the worker asked about their batch")
                    .register(meters)
                    .increment();
        }
    }

    public void measured(
            long unsent, long unanswered, long waiting, long inTransit, long toReturn, long toReturnPayouts) {
        unsentBatches.set(unsent);
        unansweredBatches.set(unanswered);
        waitingReturns.set(waiting);
        inTransitAmount.set(inTransit);
        toReturnAmount.set(toReturn);
        toReturnCount.set(toReturnPayouts);
    }

    private static void afterCommit(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            action.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }
}
