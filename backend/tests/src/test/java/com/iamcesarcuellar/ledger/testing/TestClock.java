package com.iamcesarcuellar.ledger.testing;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/**
 * The clock the product receives in the tests: every service takes its time from the {@link Clock} bean, and in
 * the tests that bean is this one. It runs with the real time plus an offset that only grows, so a test reaches a
 * hold's expiry or the next day by moving it forward, never by sleeping; and it can stop at one instant, for the tests
 * of an exact boundary. It never goes back: what one test recorded is never later than what the next one records.
 */
public final class TestClock extends Clock {

    private Duration offset = Duration.ZERO;
    private Instant frozen;

    @Override
    public ZoneId getZone() {
        return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        throw new UnsupportedOperationException("The test clock is in UTC, as the product's");
    }

    @Override
    public synchronized Instant instant() {
        return frozen != null ? frozen : Instant.now().plus(offset);
    }

    /** Moves the clock forward. */
    public synchronized void advance(Duration duration) {
        if (duration.isNegative()) {
            throw new IllegalArgumentException("The test clock never goes back");
        }
        if (frozen != null) {
            frozen = frozen.plus(duration);
        } else {
            offset = offset.plus(duration);
        }
    }

    /** Moves the clock forward to the instant (never back), and keeps it there until {@link #resume()}. */
    public synchronized Instant freezeAt(Instant at) {
        Instant now = instant();
        frozen = at.isBefore(now) ? now : at;
        return frozen;
    }

    /**
     * Keeps the clock at the next whole millisecond until {@link #resume()}: the product keeps instants to the millisecond,
     * so a test that compares instants compares the same ones.
     */
    public synchronized Instant freeze() {
        frozen = instant().truncatedTo(java.time.temporal.ChronoUnit.MILLIS).plusMillis(1);
        return frozen;
    }

    /** Lets the clock run again from where it stopped, never back. */
    public synchronized void resume() {
        if (frozen != null) {
            Duration needed = Duration.between(Instant.now(), frozen);
            if (needed.compareTo(offset) > 0) {
                offset = needed;
            }
            frozen = null;
        }
    }
}
