package com.iamcesarcuellar.ledger.simulator.bank;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

/** Business metrics of the simulated bank: files, decisions, returns, closes, deposits and faults. */
@Component
public class BankMetrics {

    private final MeterRegistry meters;

    public BankMetrics(MeterRegistry meters) {
        this.meters = meters;
    }

    void fileReceived(String outcome) {
        Counter.builder("bank.files.received")
                .description("Batch files the simulated bank received, by outcome")
                .tag("outcome", outcome)
                .register(meters)
                .increment();
    }

    void filePublished(String type, String how) {
        Counter.builder("bank.files.published")
                .description("Files the simulated bank published, by type and how")
                .tag("type", type)
                .tag("how", how)
                .register(meters)
                .increment();
    }

    void decided(String outcome, String reason) {
        Counter.builder("bank.transactions.decided")
                .description("Transactions decided at a close, by outcome and reason")
                .tag("outcome", outcome)
                .tag("reason", reason == null ? "none" : reason)
                .register(meters)
                .increment();
    }

    void returned(String reason) {
        Counter.builder("bank.transactions.returned")
                .description("Paid transactions returned at a later close, by reason")
                .tag("reason", reason)
                .register(meters)
                .increment();
    }

    void dayClosed() {
        Counter.builder("bank.days.closed")
                .description("Business days the simulated bank closed")
                .register(meters)
                .increment();
    }

    void deposited() {
        Counter.builder("bank.deposits")
                .description("Deposits into clients' accounts")
                .register(meters)
                .increment();
    }

    void faultApplied(String kind) {
        Counter.builder("bank.faults.applied")
                .description("Faults that hit a batch, by kind")
                .tag("kind", kind)
                .register(meters)
                .increment();
    }

    public void messageRefused(String reason) {
        Counter.builder("bank.messages.refused")
                .description("Participant requests the simulated bank refused, by reason")
                .tag("reason", reason)
                .register(meters)
                .increment();
    }
}
