package com.iamcesarcuellar.ledger.common.ids;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.UUID;

/**
 * Identifier factory. Every identifier is a UUID version 7 (RFC 9562): the first 48 bits hold the
 * creation time in milliseconds, so new rows land at the end of their B-tree indexes.
 */
public final class Ids {

    private static final SecureRandom RANDOM = new SecureRandom();

    private Ids() {
    }

    public static UUID newId() {
        return newId(System.currentTimeMillis());
    }

    /**
     * An identifier whose timestamp is exactly {@code at}, to the millisecond. Records whose only date
     * is their creation instant (journal entries) take both from the same reading of the clock.
     */
    public static UUID newId(Instant at) {
        return newId(at.toEpochMilli());
    }

    /** The smallest identifier of the millisecond {@code at}: a bound for ranges of time-ordered identifiers. */
    public static UUID lowestAt(Instant at) {
        return new UUID((at.toEpochMilli() << 16) | (0x7L << 12), 0x8000_0000_0000_0000L);
    }

    private static UUID newId(long millis) {
        long randomA = RANDOM.nextInt(1 << 12);
        long mostSignificant = (millis << 16) | (0x7L << 12) | randomA;
        long leastSignificant = (RANDOM.nextLong() & 0x3FFF_FFFF_FFFF_FFFFL) | 0x8000_0000_0000_0000L;
        return new UUID(mostSignificant, leastSignificant);
    }
}
