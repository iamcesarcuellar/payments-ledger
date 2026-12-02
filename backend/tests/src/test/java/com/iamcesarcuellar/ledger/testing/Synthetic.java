package com.iamcesarcuellar.ledger.testing;

import java.security.SecureRandom;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Identity documents and mobile numbers that the tests make up. They keep to the ranges of the repository's examples
 * (ADR 151): an identity number has ten digits and starts with 999, a mobile number starts with 399. The fixed examples
 * of the demo and the tests sit in 9990xxxxxx and 9991xxxxxx, and in 3990xxxxxx, 3991xxxxxx, 3995xxxxxx and 3999xxxxxx;
 * the values drawn here come from other blocks, from a strong random source, and never twice in one run, so a drawn
 * value meets neither a fixed example nor another drawn one.
 */
public final class Synthetic {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Set<String> DRAWN = ConcurrentHashMap.newKeySet();

    private Synthetic() {}

    /** A citizen's identity number (CC) of ten digits, between 9992000000 and 9999999999. */
    public static String document() {
        return draw("999", 2_000_000, 8_000_000);
    }

    /** A mobile number of ten digits, between 3992000000 and 3994999999. */
    public static String mobile() {
        return draw("399", 2_000_000, 3_000_000);
    }

    private static String draw(String prefix, int from, int count) {
        while (true) {
            String value = prefix + String.format(Locale.ROOT, "%07d", from + RANDOM.nextInt(count));
            if (DRAWN.add(value)) {
                return value;
            }
        }
    }
}
