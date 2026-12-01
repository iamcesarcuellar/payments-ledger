package com.iamcesarcuellar.ledger.common.jobs;

import java.time.Instant;
import java.util.Map;

/**
 * A background job as the system's health shows it (ADR 116): its stable name, whether it is switched on, and what it
 * has pending now with the instant of the oldest, read by its own module from its own schema. The worker measures every
 * job and keeps the measurement; the API reads it from the database, so that answering never waits for the worker.
 * Counts and instants only: never data of an organization.
 */
public interface MonitoredJob {

    /** The stable name, such as {@code balance-folding}. */
    String name();

    /** Whether the property that switches it on is true in this process. */
    boolean enabled();

    /** What waits for it now. */
    Pending pending(Instant now);

    /**
     * The observations its runs already make (such as {@code ledger.balances.fold}): each one that ends well, or with an
     * error, is a run of this job that finished well or failed. A job that makes none tells {@link JobRuns} itself.
     */
    default java.util.List<String> observations() {
        return java.util.List.of();
    }

    /** A job described by its name, its switch, the observations of its runs and how to read what it has pending. */
    static MonitoredJob of(
            String name,
            boolean enabled,
            java.util.List<String> observations,
            java.util.function.Function<Instant, Pending> pending) {
        return new MonitoredJob() {
            @Override
            public String name() {
                return name;
            }

            @Override
            public boolean enabled() {
                return enabled;
            }

            @Override
            public Pending pending(Instant now) {
                return pending.apply(now);
            }

            @Override
            public java.util.List<String> observations() {
                return observations;
            }
        };
    }

    /**
     * What waits: how many, since when the oldest (null when nothing waits), and other counts by name that tell more
     * (such as destinations disabled).
     */
    record Pending(long count, Instant oldestAt, Map<String, Long> details) {

        public Pending {
            // In the order of their names, the same from one start to the next.
            details = details == null
                    ? Map.of()
                    : java.util.Collections.unmodifiableMap(new java.util.TreeMap<>(details));
        }

        public static Pending of(long count, Instant oldestAt) {
            return new Pending(count, oldestAt, Map.of());
        }
    }
}
