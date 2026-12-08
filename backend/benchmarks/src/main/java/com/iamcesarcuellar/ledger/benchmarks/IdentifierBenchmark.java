package com.iamcesarcuellar.ledger.benchmarks;

import com.iamcesarcuellar.ledger.common.ids.Ids;
import java.time.Instant;
import java.util.UUID;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.Threads;

/**
 * A new identifier: one for each entry and one for each of its events. Every thread draws them from the same source of
 * random numbers, so it is measured alone and with eight threads at once.
 */
public class IdentifierBenchmark extends CoreBenchmark {

    private final Instant now = Instant.parse("2026-12-07T20:30:00.123Z");

    @Benchmark
    @Threads(1)
    public UUID newIdentifier() {
        return Ids.newId(now);
    }

    @Benchmark
    @Threads(8)
    public UUID newIdentifierByEightThreads() {
        return Ids.newId(now);
    }
}
