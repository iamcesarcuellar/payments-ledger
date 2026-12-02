package com.iamcesarcuellar.ledger.webhooks.internal;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Business metrics of webhooks: deliveries created and ended by outcome, attempts by outcome, the time from a delivery's
 * creation to its delivery, and destinations disabled, by reason. They count when their transaction commits.
 */
@Component
public class WebhooksMetrics {

    private final MeterRegistry meters;

    public WebhooksMetrics(MeterRegistry meters) {
        this.meters = meters;
    }

    /** created, delivered or failed. */
    void delivery(String outcome) {
        afterCommit(() -> Counter.builder("ledger.webhooks.deliveries")
                .description("Webhook deliveries created, delivered and failed")
                .tag("outcome", outcome)
                .register(meters)
                .increment());
    }

    /**
     * delivered, http_error, or connection_error for any attempt that did not reach its destination (ADR 172), whose
     * reason only the worker's log tells; manual for a resend by hand.
     */
    void attempt(String outcome, boolean manual) {
        afterCommit(() -> Counter.builder("ledger.webhooks.attempts")
                .description("Attempts of webhook deliveries, by outcome")
                .tag("outcome", outcome)
                .tag("manual", String.valueOf(manual))
                .register(meters)
                .increment());
    }

    void timeToDeliver(Duration elapsed) {
        afterCommit(() -> Timer.builder("ledger.webhooks.delivery.time")
                .description("From a delivery's creation to its delivery")
                .register(meters)
                .record(elapsed));
    }

    /** by_member or consecutive_failures. */
    void disabled(String reason) {
        afterCommit(() -> Counter.builder("ledger.webhooks.endpoints.disabled")
                .description(
                        "Webhook destinations disabled, by a member or by the system after failed deliveries in a row")
                .tag("reason", reason)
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
