package com.iamcesarcuellar.ledger.simulator.rail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The simulated rail's sweep of transfers past their deadline takes them one at a time, as the worker's jobs do
 * (ADR 138): a transfer that cannot be ended is left for the next sweep, and the ones after it are ended in this one.
 */
@Tag("unit")
class DeadlineSweeperTest {

    @Test
    void aTransferThatCannotBeEndedDoesNotStopTheSweep() {
        Instant deadline = Instant.parse("2026-12-01T15:00:20Z");
        List<Transfer> overdue = List.of(transfer(deadline), transfer(deadline), transfer(deadline));
        List<UUID> rejected = new ArrayList<>();
        TransferRepository transfers = new TransferRepository(null) {
            @Override
            public List<Transfer> overdue(long graceMillis, int limit) {
                return overdue;
            }

            @Override
            public boolean reject(UUID id, String reason) {
                if (id.equals(overdue.getFirst().id())) {
                    throw new IllegalStateException("a synthetic failure of the first transfer");
                }
                rejected.add(id);
                return true;
            }
        };
        DeadlineSweeper sweeper = new DeadlineSweeper(transfers, new SimulatorMetrics(new SimpleMeterRegistry()));

        assertThatCode(sweeper::sweep).doesNotThrowAnyException();
        assertThat(rejected).containsExactly(overdue.get(1).id(), overdue.get(2).id());
    }

    private static Transfer transfer(Instant deadline) {
        return new Transfer(
                UUID.randomUUID(),
                "900001",
                "900002",
                "E2E" + UUID.randomUUID().toString().substring(0, 8),
                null,
                null,
                null,
                1_000,
                "COP",
                "mobile",
                "3990000000",
                null,
                null,
                null,
                null,
                null,
                "key",
                "pending",
                null,
                List.of(),
                null,
                deadline.minusSeconds(20),
                deadline,
                null,
                null,
                null,
                null);
    }
}
