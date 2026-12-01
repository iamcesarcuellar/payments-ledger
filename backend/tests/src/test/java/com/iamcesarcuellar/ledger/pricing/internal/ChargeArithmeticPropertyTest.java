package com.iamcesarcuellar.ledger.pricing.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.iamcesarcuellar.ledger.pricing.ChargeConcept;
import com.iamcesarcuellar.ledger.pricing.PricingLimits;
import com.iamcesarcuellar.ledger.pricing.Rail;
import com.iamcesarcuellar.ledger.pricing.Rates;
import com.iamcesarcuellar.ledger.testing.Property;
import java.math.BigInteger;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The arithmetic of the money (ADR 51), for any amount and any valid fee, VAT and withholdings: the parts add up to
 * the amount exactly, in minor units; no part is negative; each charge is rounded half up on its own, as the ADR says,
 * checked against exact arithmetic; charges are cut only when they do not fit, withholdings first, and the fee shrinks to
 * the largest one that fits with its VAT; and rates out of their range are refused, never turned into a figure.
 */
@Tag("unit")
@Tag("properties")
class ChargeArithmeticPropertyTest {

    private static final BigInteger SCALE = BigInteger.valueOf(Rates.SCALE);

    /** A payment and the prices in force for it. */
    record Prices(long amount, FeeTariff fee, VatRate vat, List<ChargeCalculator.Withholding> withholdings) {

        @Override
        public String toString() {
            return "amount " + amount + ", fee "
                    + (fee == null
                            ? "none"
                            : fee.rate() + "/" + fee.fixedAmount() + " min " + fee.minimumAmount() + " max "
                                    + fee.maximumAmount())
                    + ", VAT " + (vat == null ? "none" : vat.rate())
                    + ", withholdings "
                    + withholdings.stream()
                            .map(ChargeCalculator.Withholding::rate)
                            .toList();
        }
    }

    @Test
    void thePartsAddUpToTheAmountAndEachChargeIsRoundedHalfUpOnItsOwn() {
        Property.of("charges of a payment", ChargeArithmeticPropertyTest::prices)
                .cases(2000, 20000)
                .check(prices -> {
                    ChargeCalculator.Result result = ChargeCalculator.compute(
                            prices.amount(), prices.fee(), prices.vat(), prices.withholdings());
                    long charged = result.charges().stream()
                            .mapToLong(ChargeCalculator.Computed::amount)
                            .sum();
                    assertThat(result.net() + charged).as("net plus charges").isEqualTo(prices.amount());
                    assertThat(result.net()).isNotNegative();
                    for (ChargeCalculator.Computed charge : result.charges()) {
                        assertThat(charge.amount()).as("a charge").isBetween(0L, charge.calculated());
                        assertThat(charge.calculated()).isNotNegative();
                    }
                    long left = prices.amount();
                    boolean cut = false;
                    List<ChargeCalculator.Computed> withholdings = result.charges().stream()
                            .filter(charge -> charge.concept() == ChargeConcept.WITHHOLDING)
                            .toList();
                    assertThat(withholdings).hasSize(prices.withholdings().size());
                    for (int index = 0; index < withholdings.size(); index++) {
                        ChargeCalculator.Computed withholding = withholdings.get(index);
                        assertThat(withholding.calculated())
                                .as("a withholding, rounded half up")
                                .isEqualTo(halfUp(
                                        prices.amount(),
                                        prices.withholdings().get(index).rate()));
                        assertThat(withholding.amount())
                                .as("withholdings first, in their order")
                                .isEqualTo(Math.min(withholding.calculated(), left));
                        cut |= withholding.amount() < withholding.calculated();
                        left -= withholding.amount();
                    }
                    assertThat(result.withholdingsCut()).isEqualTo(cut);
                    if (prices.fee() == null) {
                        assertThat(result.charges()).noneMatch(charge -> charge.concept() != ChargeConcept.WITHHOLDING);
                        assertThat(result.net()).isEqualTo(left);
                        return;
                    }
                    ChargeCalculator.Computed fee = result.charges().getFirst();
                    assertThat(fee.concept()).isEqualTo(ChargeConcept.FEE);
                    long expected = halfUp(prices.amount(), prices.fee().rate())
                            + prices.fee().fixedAmount();
                    if (prices.fee().minimumAmount() != null) {
                        expected = Math.max(expected, prices.fee().minimumAmount());
                    }
                    if (prices.fee().maximumAmount() != null) {
                        expected = Math.min(expected, prices.fee().maximumAmount());
                    }
                    assertThat(fee.calculated())
                            .as("the fee: its rate rounded, its fixed part, its bounds")
                            .isEqualTo(expected);
                    int vatRate = prices.vat() == null ? 0 : prices.vat().rate();
                    long fitted = fee.amount();
                    assertThat(fitted + halfUp(fitted, vatRate))
                            .as("the fee and its VAT fit after the withholdings")
                            .isLessThanOrEqualTo(left);
                    if (fitted < fee.calculated()) {
                        assertThat(result.feeReduced()).isTrue();
                        assertThat(fitted + 1 + halfUp(fitted + 1, vatRate))
                                .as("the fee is the largest that fits")
                                .isGreaterThan(left);
                    } else {
                        assertThat(result.feeReduced()).isFalse();
                    }
                    if (prices.vat() != null) {
                        ChargeCalculator.Computed vat = result.charges().get(1);
                        assertThat(vat.concept()).isEqualTo(ChargeConcept.VAT);
                        assertThat(vat.base())
                                .as("the VAT's base is the fee charged")
                                .isEqualTo(fitted);
                        assertThat(vat.amount())
                                .as("the VAT of the fee, rounded half up")
                                .isEqualTo(halfUp(fitted, vatRate));
                    }
                });
    }

    @Test
    void aRateOutsideItsRangeOrABaseBelowZeroIsRefusedNeverTurnedIntoAFigure() {
        Property.of("rates out of range", random -> new long[] {
                    random.nextBoolean()
                            ? -1 - random.nextLong(PricingLimits.MAX_AMOUNT)
                            : random.nextLong(PricingLimits.MAX_AMOUNT),
                    random.nextBoolean() ? Rates.SCALE + 1 + random.nextInt(1_000_000) : -1 - random.nextInt(1_000_000)
                })
                .cases(300, 3000)
                .invalidWhen(pair -> true)
                .check(pair -> assertThatThrownBy(() -> Rates.of(pair[0], (int) pair[1]))
                        .isInstanceOf(IllegalArgumentException.class));
    }

    @Test
    void theFiguresOfTheDecisionRecordComeOutToTheCentavo() {
        FeeTariff fee = fee(1200, 30_000, null, null);
        VatRate vat = new VatRate(UUID.randomUUID(), UUID.randomUUID(), 19_000, UUID.randomUUID(), Instant.EPOCH);
        List<ChargeCalculator.Withholding> withholding =
                List.of(new ChargeCalculator.Withholding(UUID.randomUUID(), UUID.randomUUID(), 1500));
        assertThat(figures(ChargeCalculator.compute(1_234_567, fee, vat, withholding)))
                .containsExactly(44_815L, 8_515L, 18_519L, 1_162_718L);
        assertThat(figures(ChargeCalculator.compute(1_000_100, fee, vat, withholding)))
                .containsExactly(42_001L, 7_980L, 15_002L, 935_117L);
        assertThat(figures(ChargeCalculator.compute(10_000, fee, vat, withholding)))
                .containsExactly(8_277L, 1_573L, 150L, 0L);
    }

    @Test
    void zeroOneCentavoAndTheLargestAmountKeepEveryRule() {
        FeeTariff fee = fee(100_000, PricingLimits.MAX_AMOUNT, null, null);
        VatRate vat = new VatRate(UUID.randomUUID(), UUID.randomUUID(), 100_000, UUID.randomUUID(), Instant.EPOCH);
        for (long amount : new long[] {0, 1, PricingLimits.MAX_AMOUNT}) {
            ChargeCalculator.Result result = ChargeCalculator.compute(amount, fee, vat, List.of());
            assertThat(result.net()
                            + result.charges().stream()
                                    .mapToLong(ChargeCalculator.Computed::amount)
                                    .sum())
                    .isEqualTo(amount);
            assertThat(result.net()).isNotNegative();
        }
        assertThat(Rates.of(PricingLimits.MAX_AMOUNT, Rates.SCALE)).isEqualTo(PricingLimits.MAX_AMOUNT);
        assertThat(Rates.of(1, 50_000)).as("half of a centavo rounds up").isEqualTo(1);
        assertThat(Rates.of(1, 49_999)).as("less than half rounds down").isZero();
    }

    private static List<Long> figures(ChargeCalculator.Result result) {
        List<Long> figures = new ArrayList<>();
        result.charges().forEach(charge -> figures.add(charge.amount()));
        figures.add(result.net());
        return figures;
    }

    /** The exact rate of a base, rounded half up, in arbitrary precision. */
    private static long halfUp(long base, int rate) {
        BigInteger product = BigInteger.valueOf(base).multiply(BigInteger.valueOf(rate));
        return product.add(SCALE.divide(BigInteger.TWO)).divide(SCALE).longValueExact();
    }

    private static Prices prices(SplittableRandom random) {
        long amount = Property.between(random, 0L, PricingLimits.MAX_AMOUNT);
        FeeTariff fee = null;
        if (random.nextInt(5) > 0) {
            Long minimum = random.nextInt(3) == 0 ? Property.between(random, 0L, Math.max(0, amount)) : null;
            Long maximum = random.nextInt(3) == 0
                    ? Property.between(random, minimum == null ? 0 : minimum, PricingLimits.MAX_AMOUNT)
                    : null;
            fee = fee(
                    Property.between(random, 0, Rates.SCALE),
                    Property.between(random, 0L, Math.max(1, amount * 2)),
                    minimum,
                    maximum);
        }
        VatRate vat = random.nextInt(4) > 0
                ? new VatRate(
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        Property.between(random, 0, Rates.SCALE),
                        UUID.randomUUID(),
                        Instant.EPOCH)
                : null;
        List<ChargeCalculator.Withholding> withholdings = new ArrayList<>();
        int rules = random.nextInt(PricingLimits.MAX_ENABLED_WITHHOLDINGS + 1);
        int total = 0;
        for (int rule = 0; rule < rules && total < PricingLimits.MAX_TOTAL_WITHHOLDING_RATE; rule++) {
            int rate = Property.between(random, 1, PricingLimits.MAX_TOTAL_WITHHOLDING_RATE - total);
            total += rate;
            withholdings.add(new ChargeCalculator.Withholding(UUID.randomUUID(), UUID.randomUUID(), rate));
        }
        return new Prices(amount, fee, vat, withholdings);
    }

    private static FeeTariff fee(int rate, long fixed, Long minimum, Long maximum) {
        return new FeeTariff(
                UUID.randomUUID(),
                UUID.randomUUID(),
                Rail.INSTANT,
                null,
                true,
                rate,
                fixed,
                minimum,
                maximum,
                UUID.randomUUID(),
                Instant.EPOCH);
    }
}
