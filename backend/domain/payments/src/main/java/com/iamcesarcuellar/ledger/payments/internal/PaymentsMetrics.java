package com.iamcesarcuellar.ledger.payments.internal;

import com.iamcesarcuellar.ledger.payments.KeyType;
import com.iamcesarcuellar.ledger.payments.PaymentStatus;
import com.iamcesarcuellar.ledger.payments.RefundStatus;
import com.iamcesarcuellar.ledger.payments.ReturnStatus;
import com.iamcesarcuellar.ledger.payments.StatusReason;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Business metrics of payments. Outcomes count when their transaction commits; refused rail messages count at
 * once. The worker reports, besides, the accepted payments waiting for the rail and the age of the oldest.
 */
@Component
public class PaymentsMetrics {

    private final MeterRegistry meters;

    public PaymentsMetrics(MeterRegistry meters) {
        this.meters = meters;
    }

    /** A payment accepted or rejected (with its reason), and how long after the payer's order the answer left. */
    void decided(PaymentStatus outcome, StatusReason reason, Instant orderedAt, Instant now) {
        afterCommit(() -> {
            Counter.builder("ledger.payments.incoming.decided")
                    .description(
                            "Incoming payments accepted or rejected by the ledger, by outcome and rejection reason")
                    .tag("outcome", outcome.code())
                    .tag("reason", reason == null ? "none" : reason.code())
                    .register(meters)
                    .increment();
            if (orderedAt != null) {
                Timer.builder("ledger.payments.incoming.answer.duration")
                        .description("From the rail's acceptance of the payer's order to the ledger's answer")
                        .register(meters)
                        .record(Duration.between(orderedAt, now).abs());
            }
        });
    }

    /** A payment that ended completed, unapplied or failed, and how long after the payer's order its entry came. */
    void resolved(PaymentStatus outcome, StatusReason reason, Instant orderedAt, Instant now) {
        afterCommit(() -> {
            Counter.builder("ledger.payments.incoming.resolved")
                    .description(
                            "Accepted incoming payments that ended, by outcome (completed, unapplied, failed) and reason")
                    .tag("outcome", outcome.code())
                    .tag("reason", reason == null ? "none" : reason.code())
                    .register(meters)
                    .increment();
            if (orderedAt != null && outcome != PaymentStatus.FAILED) {
                Timer.builder("ledger.payments.incoming.entry.duration")
                        .description("From the rail's acceptance of the payer's order to the entry that credits it")
                        .register(meters)
                        .record(Duration.between(orderedAt, now).abs());
            }
        });
    }

    void returnResolved(ReturnStatus outcome) {
        afterCommit(() -> Counter.builder("ledger.payments.returns.resolved")
                .description("Returns of incoming payments, by outcome: completed or rejected")
                .tag("outcome", outcome.code())
                .register(meters)
                .increment());
    }

    /**
     * A hold of the release schedule placed when a payment was credited, or released early because the payment is
     * being returned; those that reach their date are counted by the worker as expiries of holds whose origin is an
     * incoming_payment.
     */
    void releaseHold(String outcome) {
        afterCommit(() -> Counter.builder("ledger.payments.release.holds")
                .description("Holds of the release schedule placed on credited payments, or released by a return")
                .tag("outcome", outcome)
                .register(meters)
                .increment());
    }

    void refundRequested() {
        afterCommit(() -> Counter.builder("ledger.payments.refunds.requested")
                .description("Refunds of incoming payments asked for")
                .register(meters)
                .increment());
    }

    void refundResolved(RefundStatus outcome) {
        afterCommit(() -> Counter.builder("ledger.payments.refunds.resolved")
                .description("Refunds of incoming payments, by outcome: completed or rejected")
                .tag("outcome", outcome.code())
                .register(meters)
                .increment());
    }

    void returnRequested() {
        afterCommit(() -> Counter.builder("ledger.payments.returns.requested")
                .description("Returns of incoming payments asked for")
                .register(meters)
                .increment());
    }

    /** A rail message the ledger refused: an unknown payment, one not accepted, or one that contradicts its outcome. */
    public void messageRejected(String reason) {
        Counter.builder("ledger.payments.rail.messages.rejected")
                .description("Messages from the rail the ledger refused, by reason")
                .tag("reason", reason)
                .register(meters)
                .increment();
    }

    /** A repeated rail message that had no effect, by message: order or notice. */
    void messageRepeated(String message) {
        Counter.builder("ledger.payments.rail.messages.repeated")
                .description("Messages from the rail received again and answered without a second effect")
                .tag("message", message)
                .register(meters)
                .increment();
    }

    /** A status query to the rail, by operation (transfer or return) and what it answered. */
    public void statusQueried(String operation, String outcome) {
        Counter.builder("ledger.payments.rail.status.queries")
                .description("Status queries sent to the rail by the worker, by operation and answer")
                .tag("operation", operation)
                .tag("outcome", outcome)
                .register(meters)
                .increment();
    }

    void keyChanged(KeyType type, String outcome) {
        afterCommit(() -> Counter.builder("ledger.payments.keys")
                .description("Payment keys registered, refused or cancelled, by key type")
                .tag("key.type", type.code())
                .tag("outcome", outcome)
                .register(meters)
                .increment());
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
