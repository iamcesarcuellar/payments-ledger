package com.iamcesarcuellar.ledger.testing;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * The tests' own small harness of properties (ADR 125): a property generates cases from a seeded random and checks each.
 * Each property's seed comes from the run's seed and the property's name, and each case's from the property's seed and
 * its number, so a property's cases never depend on which other tests ran before it. A failing case fails the test with
 * the run's seed, the property, the case's number and its own seed, and the case itself; the run is repeated with
 * {@code SEED=}. A counterexample once found is kept as a fixed case: its seed is passed to {@link #fixed}, and those run
 * first, every time. What a property shows is that the cases it generated hold; it does not exhaust the space.
 */
public final class Property<T> {

    /** One check of one case; it may throw anything, which fails the case. */
    @FunctionalInterface
    public interface Check<T> {
        void accept(T value) throws Exception;
    }

    private final String name;
    private final Function<SplittableRandom, T> generator;
    private int cases = 100;
    private final List<Long> fixed = new ArrayList<>();
    private Predicate<T> invalid = value -> false;

    private Property(String name, Function<SplittableRandom, T> generator) {
        this.name = name;
        this.generator = generator;
    }

    /** A property named {@code name} over the values the generator draws. */
    public static <T> Property<T> of(String name, Function<SplittableRandom, T> generator) {
        return new Property<>(name, generator);
    }

    /** How many cases a run generates: the normal figure, or the soak one in a long run (ADR 129). */
    public Property<T> cases(int normal, int soak) {
        this.cases = TestRun.scaled(normal, soak);
        return this;
    }

    /** Cases kept from earlier failures, by their own seed: they run first, every time. */
    public Property<T> fixed(long... seeds) {
        for (long seed : seeds) {
            fixed.add(seed);
        }
        return this;
    }

    /** Which generated cases are invalid on purpose, for the run's summary. */
    public Property<T> invalidWhen(Predicate<T> test) {
        this.invalid = test;
        return this;
    }

    /** Generates the cases and checks each; the first that fails fails the test, with how to repeat it. */
    public void check(Check<T> property) {
        long propertySeed = mix(TestRun.seed() ^ (name.hashCode() * 0x9E3779B97F4A7C15L));
        List<Long> seeds = new ArrayList<>(fixed);
        for (int number = 0; number < cases; number++) {
            seeds.add(mix(propertySeed + number * 0xBF58476D1CE4E5B9L));
        }
        long invalidCount = 0;
        int number = 0;
        try {
            for (long seed : seeds) {
                T value = generator.apply(new SplittableRandom(seed));
                if (invalid.test(value)) {
                    invalidCount++;
                }
                try {
                    property.accept(value);
                } catch (Throwable failed) {
                    String which = number < fixed.size()
                            ? "fixed case " + (number + 1)
                            : "case " + (number - fixed.size() + 1) + " of " + cases;
                    throw new AssertionError(
                            "Property '" + name + "' failed on " + which + " (its seed " + seed + "; run seed "
                                    + TestRun.seed() + ", " + TestRun.repeat() + "): " + describe(value) + "\n"
                                    + failed,
                            failed);
                }
                number++;
            }
        } finally {
            RunCounters.property(name, number, invalidCount);
        }
    }

    private static String describe(Object value) {
        String text = String.valueOf(value);
        return text.length() > 4000 ? text.substring(0, 4000) + "..." : text;
    }

    /** SplitMix64's finalizer: spreads nearby seeds far apart. */
    static long mix(long value) {
        long z = value + 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /** A number in [low, high], with its edges drawn more often than the rest. */
    public static long between(SplittableRandom random, long low, long high) {
        int pick = random.nextInt(10);
        if (pick == 0) {
            return low;
        }
        if (pick == 1) {
            return high;
        }
        if (pick == 2 && high - low > 2) {
            return low + 1;
        }
        if (pick == 3) {
            // Small values: the centavos where rounding and fitting are hardest.
            return Math.min(high, low + random.nextLong(Math.min(1000, high - low + 1)));
        }
        if (pick == 4) {
            // Any order of magnitude, evenly.
            int digits = 1 + random.nextInt(Math.max(1, Long.toString(high).length()));
            long magnitude = (long) Math.pow(10, digits - 1);
            long value = magnitude + random.nextLong(Math.max(1, Math.min(high, magnitude * 10 - 1) - magnitude + 1));
            return Math.max(low, Math.min(high, value));
        }
        return low + random.nextLong(high - low + 1);
    }

    public static int between(SplittableRandom random, int low, int high) {
        return (int) between(random, (long) low, (long) high);
    }

    public static <E> E pick(SplittableRandom random, List<E> values) {
        return values.get(random.nextInt(values.size()));
    }
}
