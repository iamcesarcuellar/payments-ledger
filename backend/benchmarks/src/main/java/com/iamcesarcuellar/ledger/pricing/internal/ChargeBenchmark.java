package com.iamcesarcuellar.ledger.pricing.internal;

import com.iamcesarcuellar.ledger.benchmarks.CoreBenchmark;
import com.iamcesarcuellar.ledger.pricing.Rail;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.openjdk.jmh.annotations.Benchmark;

/**
 * What a merchant's payment pays: once for each payment, whose amount covers its charges; and the rare one whose amount
 * does not, where the fee that fits is searched for. The rates are examples.
 */
public class ChargeBenchmark extends CoreBenchmark {

    private final UUID organization = UUID.fromString("0198a6d2-5a10-7bbb-8ccc-0123456789ab");
    private final UUID actor = UUID.fromString("0198a6d2-5a11-7c3e-9b7e-6f1d2c3b4a59");
    private final UUID version = UUID.fromString("0198a6d2-5a16-7aaa-8bbb-0123456789ab");
    private final Instant since = Instant.parse("2026-12-01T00:00:00Z");
    private final FeeTariff fee =
            new FeeTariff(version, organization, Rail.INSTANT, null, true, 1_200, 30_000L, null, null, actor, since);
    private final VatRate vat = new VatRate(version, organization, 19_000, actor, since);
    private final List<ChargeCalculator.Withholding> withholdings = List.of(
            new ChargeCalculator.Withholding(version, version, 2_500),
            new ChargeCalculator.Withholding(version, version, 414));
    private long amount = 5_000_000;
    private long tooSmall = 20_000;

    @Benchmark
    public Object chargesOfAPayment() {
        return ChargeCalculator.compute(amount, fee, vat, withholdings);
    }

    @Benchmark
    public Object chargesThatDoNotFit() {
        return ChargeCalculator.compute(tooSmall, fee, vat, withholdings);
    }
}
