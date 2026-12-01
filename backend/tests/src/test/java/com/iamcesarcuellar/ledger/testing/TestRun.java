package com.iamcesarcuellar.ledger.testing;

import java.security.SecureRandom;
import java.util.Locale;

/**
 * What this run of the tests is (ADR 125, 129): its size, the seed of every random choice it makes, and whether it needs
 * the test database. The seed comes from {@code -Dledger.tests.seed} (make passes {@code SEED=}); without one a new seed
 * is drawn, and the summary and every failure print it, so that any run can be repeated exactly.
 */
public final class TestRun {

    /** The normal run, the one every change runs, and the long one of make test-soak. */
    public enum Size {
        NORMAL,
        SOAK
    }

    private static final long SEED = initialSeed();
    private static final Size SIZE = initialSize();

    private TestRun() {}

    public static long seed() {
        return SEED;
    }

    public static Size size() {
        return SIZE;
    }

    public static boolean soak() {
        return SIZE == Size.SOAK;
    }

    /** The normal figure, or the soak one in a long run. */
    public static int scaled(int normal, int soak) {
        return soak() ? soak : normal;
    }

    /** Whether the run needs the test database (every set but the one that runs without it). */
    public static boolean needsDatabase() {
        return "required".equals(System.getProperty("ledger.tests.database", "required"));
    }

    /** How to repeat this run, for a failure's message. */
    public static String repeat() {
        return "repeat with SEED=" + SEED + (soak() ? " (make test-soak)" : "");
    }

    private static long initialSeed() {
        String given = System.getProperty("ledger.tests.seed", "").strip();
        if (!given.isEmpty()) {
            return Long.parseLong(given);
        }
        // 48 bits: short enough to copy from a failure's message, wide enough never to repeat by chance.
        return new SecureRandom().nextLong() & 0xFFFF_FFFF_FFFFL;
    }

    private static Size initialSize() {
        return Size.valueOf(
                System.getProperty("ledger.tests.size", "normal").strip().toUpperCase(Locale.ROOT));
    }
}
