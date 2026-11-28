package com.iamcesarcuellar.ledger.testing;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * What the tests of a run generated and ran, counted while they run and printed by {@link RunSummary} at the end
 * (ADR 125, 126, 128): every figure of the summary comes from here or from JUnit, none is written by hand.
 */
public final class RunCounters {

    /** A property: how many runs of it and how many cases they generated, valid and invalid. */
    public record PropertyCount(long runs, long cases, long invalid) {
    }

    /** A concurrency scenario: the most threads it released at once, its operations and its rounds. */
    public record ScenarioCount(int threads, long operations, int rounds) {
    }

    private static final Map<String, long[]> PROPERTIES = new ConcurrentHashMap<>();
    private static final Map<String, long[]> SCENARIOS = new ConcurrentHashMap<>();
    private static final AtomicLong GUARANTEE_CASES = new AtomicLong();
    private static final AtomicLong TABLE_CASES = new AtomicLong();
    private static final AtomicLong DEADLOCKS = new AtomicLong();

    private RunCounters() {
    }

    public static void property(String name, long cases, long invalid) {
        long[] counts = PROPERTIES.computeIfAbsent(name, key -> new long[3]);
        synchronized (counts) {
            counts[0]++;
            counts[1] += cases;
            counts[2] += invalid;
        }
    }

    public static void scenario(String name, int threads, long operations) {
        long[] counts = SCENARIOS.computeIfAbsent(name, key -> new long[3]);
        synchronized (counts) {
            counts[0] = Math.max(counts[0], threads);
            counts[1] += operations;
            counts[2]++;
        }
    }

    public static void guaranteeCase() {
        GUARANTEE_CASES.incrementAndGet();
    }

    public static void tableCase() {
        TABLE_CASES.incrementAndGet();
    }

    public static void deadlocks(long counted) {
        DEADLOCKS.addAndGet(counted);
    }

    static Map<String, PropertyCount> properties() {
        Map<String, PropertyCount> copy = new java.util.TreeMap<>();
        PROPERTIES.forEach((name, counts) -> {
            synchronized (counts) {
                copy.put(name, new PropertyCount(counts[0], counts[1], counts[2]));
            }
        });
        return copy;
    }

    static Map<String, ScenarioCount> scenarios() {
        Map<String, ScenarioCount> copy = new java.util.TreeMap<>();
        SCENARIOS.forEach((name, counts) -> {
            synchronized (counts) {
                copy.put(name, new ScenarioCount((int) counts[0], counts[1], (int) counts[2]));
            }
        });
        return copy;
    }

    static long guaranteeCases() {
        return GUARANTEE_CASES.get();
    }

    static long tableCases() {
        return TABLE_CASES.get();
    }

    static long deadlocks() {
        return DEADLOCKS.get();
    }
}
