package com.iamcesarcuellar.ledger.identity.internal;

import com.iamcesarcuellar.ledger.benchmarks.CoreBenchmark;
import org.openjdk.jmh.annotations.Benchmark;

/** The digest an API token is looked up by: once for each request that carries one. The token is an example. */
public class TokenBenchmark extends CoreBenchmark {

    private final String token = "plt_" + "example".repeat(7).substring(0, 43);

    @Benchmark
    public byte[] digestOfAToken() {
        return ApiTokenService.hash(token);
    }
}
