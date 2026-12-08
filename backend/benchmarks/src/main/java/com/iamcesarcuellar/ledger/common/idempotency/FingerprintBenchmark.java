package com.iamcesarcuellar.ledger.common.idempotency;

import com.iamcesarcuellar.ledger.benchmarks.CoreBenchmark;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.openjdk.jmh.annotations.Benchmark;
import tools.jackson.databind.json.JsonMapper;

/** The fingerprint of a write, which tells a retry from another request: once for each write with a key (ADR 5). */
public class FingerprintBenchmark extends CoreBenchmark {

    private final JsonMapper mapper = JsonMapper.builder().build();
    private final UUID caller = UUID.fromString("0198a6d2-5a11-7c3e-9b7e-6f1d2c3b4a59");
    private final byte[] transfer = """
            {"description":"Load transfer","lines":[
              {"accountId":"0198a6d2-5a12-7aaa-8bbb-0123456789ab","side":"debit","amount":1250000,"currency":"COP"},
              {"accountId":"0198a6d2-5a13-7ccc-9ddd-0123456789ab","side":"credit","amount":1250000,"currency":"COP"}]}
            """.getBytes(StandardCharsets.UTF_8);

    @Benchmark
    public byte[] fingerprintOfATransfer() {
        return Fingerprints.of(mapper, caller, "POST", "/api/v1/entries", transfer);
    }
}
