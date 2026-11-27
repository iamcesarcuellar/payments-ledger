package com.iamcesarcuellar.ledger.pricing;

/**
 * Rates are integers in thousandths of a percent: 1200 is 1.2 %, 19000 is 19 %, {@link #SCALE} is 100 %. A rate of an
 * amount is rounded half up to the minor unit, in integers only and without overflow for any amount the ledger takes
 * (up to 10^15 - 1): the amount is split into a multiple of the scale and a remainder, so no product passes 10^15
 * (ADR 51).
 */
public final class Rates {

    /** 100 %, in thousandths of a percent. */
    public static final int SCALE = 100_000;

    private Rates() {
    }

    /** {@code rate} of {@code base}, rounded half up: both are at least zero, the rate at most {@link #SCALE}. */
    public static long of(long base, int rate) {
        if (base < 0 || rate < 0 || rate > SCALE) {
            throw new IllegalArgumentException("A rate of 0 to " + SCALE + " applies to an amount of zero or more");
        }
        long whole = base / SCALE;
        long rest = base % SCALE;
        return Math.addExact(Math.multiplyExact(whole, rate), (rest * rate + SCALE / 2) / SCALE);
    }
}
