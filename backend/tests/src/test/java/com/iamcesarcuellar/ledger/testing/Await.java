package com.iamcesarcuellar.ledger.testing;

import java.time.Duration;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * Waiting for a condition, with a limit (the phase's third rule): no test sleeps a fixed time to pass. The condition is
 * asked again every few milliseconds until it holds or the limit passes, and then the test fails saying what it waited
 * for.
 */
public final class Await {

    private static final long PAUSE_NANOS = Duration.ofMillis(10).toNanos();

    private Await() {
    }

    public static void until(String what, Duration limit, BooleanSupplier condition) {
        long deadline = System.nanoTime() + limit.toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("Waited " + limit + " for " + what + ", and it did not happen");
            }
            LockSupport.parkNanos(PAUSE_NANOS);
        }
    }

    /** Asks until the answer is not null; answers it. */
    public static <T> T value(String what, Duration limit, Supplier<T> answer) {
        long deadline = System.nanoTime() + limit.toNanos();
        T value = answer.get();
        while (value == null) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("Waited " + limit + " for " + what + ", and it did not happen");
            }
            LockSupport.parkNanos(PAUSE_NANOS);
            value = answer.get();
        }
        return value;
    }
}
