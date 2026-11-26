package com.iamcesarcuellar.ledger.ledger.internal;

import com.iamcesarcuellar.ledger.ledger.EntryKind;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Business counters of the ledger. Entries and lines count when their transaction commits; refusals
 * count at once, by the problem type that refused them. The duration of recording an entry is the
 * {@code ledger.entries.record} observation (a timer and a span).
 */
@Component
public class LedgerMetrics {

    private final MeterRegistry meters;

    public LedgerMetrics(MeterRegistry meters) {
        this.meters = meters;
    }

    void recorded(EntryKind kind, int lines) {
        afterCommit(() -> {
            Counter.builder("ledger.entries.recorded")
                    .description("Journal entries recorded, by kind")
                    .tag("entry.kind", kind.code())
                    .register(meters)
                    .increment();
            Counter.builder("ledger.entries.lines.recorded")
                    .description("Lines of the journal entries recorded, by kind of entry")
                    .tag("entry.kind", kind.code())
                    .register(meters)
                    .increment(lines);
        });
    }

    void rejected(String reason) {
        Counter.builder("ledger.entries.rejected")
                .description("Entries refused before recording, by problem type")
                .tag("reason", reason)
                .register(meters)
                .increment();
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
