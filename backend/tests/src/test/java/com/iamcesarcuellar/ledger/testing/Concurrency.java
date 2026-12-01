package com.iamcesarcuellar.ledger.testing;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * How a concurrency test asserts something (ADR 126): real platform threads, each with its own HTTP connection to the
 * tests' server and through it real connections to the test database, held at a gate and released at once on the same
 * operations. A round ends when every thread is done; then the test asserts its own condition, and this harness what every
 * round must keep: no operation threw what it did not expect (an answer of the server above 499 counts as one, unless the
 * test cut that very connection on purpose), the product met no deadlock (no SQL error 40P01, counted on every connection
 * of the product), and every invariant of the organizations involved holds. What a round shows is that the defect did not
 * appear in the runs made, not that it cannot happen.
 */
public final class Concurrency {

    /** One operation of a round; it answers what it saw, or throws what it did not expect. */
    @FunctionalInterface
    public interface Operation<T> {
        T run(int number) throws Exception;
    }

    private Concurrency() {}

    /** The threads a scenario releases at once in this run's size (ADR 129). */
    public static int threads(int normal, int soak) {
        return TestRun.scaled(normal, soak);
    }

    /** The rounds a scenario repeats in this run's size. */
    public static int rounds() {
        return TestRun.scaled(3, 10);
    }

    /**
     * Runs {@code operations} operations on {@code threads} threads released at once, each thread taking the next number
     * until none is left; answers every result in the order of the numbers. Fails with the first unexpected exception, after
     * every thread has stopped.
     */
    public static <T> List<T> round(String scenario, int threads, int operations, Operation<T> operation) {
        long deadlocks = FaultPoint.errors("40P01");
        List<Object> results = Collections.synchronizedList(new ArrayList<>(Collections.nCopies(operations, null)));
        ConcurrentLinkedQueue<Throwable> failures = new ConcurrentLinkedQueue<>();
        AtomicInteger next = new AtomicInteger();
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch gate = new CountDownLatch(1);
        List<Thread> workers = new ArrayList<>(threads);
        for (int index = 0; index < threads; index++) {
            workers.add(Thread.ofPlatform().name(scenario + "-" + index).start(() -> {
                ready.countDown();
                try {
                    gate.await();
                    for (int number = next.getAndIncrement(); number < operations; number = next.getAndIncrement()) {
                        try {
                            results.set(number, operation.run(number));
                        } catch (Throwable unexpected) {
                            failures.add(new AssertionError(
                                    "Operation " + number + " of " + scenario + " threw: " + unexpected, unexpected));
                        }
                    }
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }));
        }
        try {
            if (!ready.await(1, TimeUnit.MINUTES)) {
                throw new AssertionError("The threads of " + scenario + " did not start");
            }
            gate.countDown();
            for (Thread worker : workers) {
                worker.join(TimeUnit.MINUTES.toMillis(5));
                if (worker.isAlive()) {
                    throw new AssertionError("A thread of " + scenario + " did not finish within five minutes: "
                            + java.util.Arrays.toString(worker.getStackTrace()));
                }
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new AssertionError("Interrupted while " + scenario + " ran");
        }
        RunCounters.scenario(scenario, threads, operations);
        if (!failures.isEmpty()) {
            AssertionError first = new AssertionError(
                    failures.size() + " operations of " + scenario + " failed; the first: "
                            + failures.peek().getMessage() + "; " + TestRun.repeat(),
                    failures.peek());
            failures.stream().skip(1).limit(5).forEach(first::addSuppressed);
            throw first;
        }
        long counted = FaultPoint.errors("40P01") - deadlocks;
        RunCounters.deadlocks(counted);
        if (counted > 0) {
            throw new AssertionError(scenario + " met " + counted + " deadlocks in the database; " + TestRun.repeat());
        }
        @SuppressWarnings("unchecked")
        List<T> answered = (List<T>) new ArrayList<>(results);
        return answered;
    }

    /** An answer of the server that is no error of its own: anything below 500. */
    public static Api.Reply noServerError(Api.Reply reply, String what) {
        if (reply.status() >= 500) {
            throw new AssertionError(what + " → " + reply.status() + " " + reply.text());
        }
        return reply;
    }
}
