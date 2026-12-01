package com.iamcesarcuellar.ledger.ledger.internal;

import com.iamcesarcuellar.ledger.ledger.EntryKind;
import com.iamcesarcuellar.ledger.ledger.HoldStatus;
import com.iamcesarcuellar.ledger.ledger.Origin;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Business counters of the ledger. Entries, lines and holds count when their transaction commits;
 * refusals count at once, by the problem type that refused them. The durations are observations (a timer
 * and a span each): {@code ledger.entries.record} and {@code ledger.holds.place}, {@code .capture} and
 * {@code .release}. Expiries are counted by the worker, under the same name as the other resolutions.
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

    void holdCreated(String currency, Origin origin) {
        afterCommit(() -> Counter.builder("ledger.holds.created")
                .description(
                        "Holds placed, by currency and by the type of operation they come from (none when by hand)")
                .tag("currency", currency)
                .tag("origin", originTag(origin))
                .register(meters)
                .increment());
    }

    /** A hold captured or released here; expiries are counted by the worker, with the same tags. */
    void holdResolved(HoldStatus outcome, Origin origin) {
        afterCommit(() -> Counter.builder("ledger.holds.resolved")
                .description("Holds resolved, by outcome (captured, released or expired) and by the type of operation "
                        + "they come from: a release schedule's holds come from an incoming_payment")
                .tag("outcome", outcome.code())
                .tag("origin", originTag(origin))
                .register(meters)
                .increment());
    }

    /** The type of operation a hold comes from, as a tag: none for holds placed by hand. */
    public static String originTag(Origin origin) {
        return origin == null ? "none" : origin.type();
    }

    /** A hold operation refused: {@code operation} is place, capture or release. */
    void holdRejected(String operation, String reason) {
        Counter.builder("ledger.holds.rejected")
                .description("Hold operations refused, by operation and problem type")
                .tag("operation", operation)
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
