package com.iamcesarcuellar.ledger.common.ids;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Identifier factory. Every identifier is a UUID version 7 (RFC 9562): the first 48 bits hold the
 * creation time in milliseconds, so new rows land at the end of their B-tree indexes. Within one process, the
 * identifiers of one millisecond grow in the order they were made (the monotonic random method of RFC 9562, section
 * 6.2): a list ordered by identifier, newest first, shows two rows a request made in the same millisecond in the order
 * it made them (ADR 293).
 */
public final class Ids {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final long LOW_BITS = 0x3FFF_FFFF_FFFF_FFFFL;
    private static final int HIGH_BITS = (1 << 12) - 1;
    private static final int MILLISECONDS_KEPT = 1024;

    /**
     * The random bits of the last identifier made for each of the latest milliseconds asked for, {high, low}: a request
     * that takes its instant once and makes several identifiers with it keeps their order, whatever other requests make
     * meanwhile.
     */
    private static final Map<Long, long[]> LAST = new LinkedHashMap<>() {
        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, long[]> eldest) {
            return size() > MILLISECONDS_KEPT;
        }
    };

    private Ids() {}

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

    /**
     * The 74 bits after the timestamp are random for the first identifier of a millisecond; each later one of the same
     * millisecond takes the last one's plus a random step, so that it sorts after it. Should they run out, which takes
     * more identifiers in one millisecond than a process makes, they start again at random.
     */
    private static synchronized UUID newId(long millis) {
        long[] last = LAST.get(millis);
        long step = 1L + RANDOM.nextInt(1 << 24);
        long high;
        long low;
        if (last != null && last[1] <= LOW_BITS - step) {
            high = last[0];
            low = last[1] + step;
        } else if (last != null && last[0] < HIGH_BITS) {
            high = last[0] + 1;
            low = last[1] - (LOW_BITS - step) - 1;
        } else {
            high = RANDOM.nextInt(HIGH_BITS + 1);
            low = RANDOM.nextLong() & LOW_BITS;
        }
        LAST.put(millis, new long[] {high, low});
        long mostSignificant = (millis << 16) | (0x7L << 12) | high;
        long leastSignificant = low | 0x8000_0000_0000_0000L;
        return new UUID(mostSignificant, leastSignificant);
    }
}
