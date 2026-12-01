package com.iamcesarcuellar.ledger.simulator.rail;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import org.springframework.stereotype.Component;

/** Business metrics of the simulated rail: transfers, returns, faults and the directory. */
@Component
public class SimulatorMetrics {

    private final MeterRegistry meters;

    public SimulatorMetrics(MeterRegistry meters) {
        this.meters = meters;
    }

    void transferAccepted(String channel) {
        Counter.builder("rail.transfers.received")
                .description("Payers' orders the rail took, by channel (key, static or dynamic QR)")
                .tag("channel", channel)
                .register(meters)
                .increment();
    }

    void transferResolved(String outcome, String reason, Duration took) {
        Counter.builder("rail.transfers.resolved")
                .description("Transfers settled or rejected, by outcome and reason")
                .tag("outcome", outcome)
                .tag("reason", reason == null ? "none" : reason)
                .register(meters)
                .increment();
        if (took != null) {
            Timer.builder("rail.transfers.duration")
                    .description("From the rail's acceptance of an order to its outcome")
                    .tag("outcome", outcome)
                    .register(meters)
                    .record(took);
        }
    }

    void faultApplied(String kind, String operation) {
        Counter.builder("rail.faults.applied")
                .description("Faults that hit an operation, by kind and operation")
                .tag("kind", kind)
                .tag("operation", operation)
                .register(meters)
                .increment();
    }

    void returnResolved(String outcome, String reason) {
        Counter.builder("rail.returns.resolved")
                .description("Returns settled or rejected, by outcome and reason")
                .tag("outcome", outcome)
                .tag("reason", reason == null ? "none" : reason)
                .register(meters)
                .increment();
    }

    void directoryChanged(String operation, String outcome) {
        Counter.builder("rail.directory.keys")
                .description("Key registrations and cancellations, by outcome")
                .tag("operation", operation)
                .tag("outcome", outcome)
                .register(meters)
                .increment();
    }

    public void messageRefused(String reason) {
        Counter.builder("rail.messages.refused")
                .description("Participant messages the rail refused, by reason")
                .tag("reason", reason)
                .register(meters)
                .increment();
    }
}
