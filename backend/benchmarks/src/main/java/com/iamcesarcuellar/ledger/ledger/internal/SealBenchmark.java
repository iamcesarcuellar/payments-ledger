package com.iamcesarcuellar.ledger.ledger.internal;

import com.iamcesarcuellar.ledger.benchmarks.CoreBenchmark;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.openjdk.jmh.annotations.Benchmark;

/** The digest an entry is sealed with: once for each entry, when its batch is sealed, and again when it is verified. */
public class SealBenchmark extends CoreBenchmark {

    private final UUID organization = UUID.fromString("0198a6d2-5a10-7bbb-8ccc-0123456789ab");
    private final CanonicalForm.SealedEntry transfer = new CanonicalForm.SealedEntry(
            UUID.fromString("0198a6d2-5a15-7fff-8aaa-0123456789ab"),
            organization,
            "manual",
            "Load transfer",
            2,
            Instant.parse("2026-12-07T20:30:00.123Z"),
            UUID.fromString("0198a6d2-5a11-7c3e-9b7e-6f1d2c3b4a59"),
            null,
            null,
            null,
            List.of(
                    new CanonicalForm.SealedLine(
                            1, UUID.fromString("0198a6d2-5a12-7aaa-8bbb-0123456789ab"), "COP", "debit", 1_250_000),
                    new CanonicalForm.SealedLine(
                            2, UUID.fromString("0198a6d2-5a13-7ccc-9ddd-0123456789ab"), "COP", "credit", 1_250_000)));

    @Benchmark
    public byte[] digestOfAnEntry() {
        return CanonicalForm.digest(CanonicalForm.entry(transfer));
    }
}
