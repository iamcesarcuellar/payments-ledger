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
        until(what, limit, pause(), condition);
    }

    /** As {@link #until(String, Duration, BooleanSupplier)}, asking every {@code pause}. */
    public static void until(String what, Duration limit, Duration pause, BooleanSupplier condition) {
        long deadline = System.nanoTime() + limit.toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("Waited " + limit + " for " + what + ", and it did not happen");
            }
            LockSupport.parkNanos(pause.toNanos());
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
            LockSupport.parkNanos(pause().toNanos());
            value = answer.get();
        }
        return value;
    }

    /**
     * How long a wait pauses between two questions: a few milliseconds in the tests' own application, a quarter of a
     * second against the stack under test, whose every question is a request to another service.
     */
    private static Duration pause() {
        return Stack.running() ? Duration.ofMillis(250) : Duration.ofNanos(PAUSE_NANOS);
    }
}
