package com.iamcesarcuellar.ledger.common.jobs;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * When each background job of this process last finished a run well, and last failed (ADR 116). A job tells it at the end
 * of each run; the worker's monitor keeps it in the database with what the job has pending. Only the name of the
 * failure's class is kept: a message may carry data.
 */
public class JobRuns {

    /** What one job's runs came to. */
    public record Runs(Instant lastSucceededAt, Instant lastFailedAt, String lastFailure) {}

    private final Map<String, Runs> runs = new ConcurrentHashMap<>();
    private final Clock clock;

    public JobRuns(Clock clock) {
        this.clock = clock;
    }

    public void succeeded(String job) {
        Instant now = clock.instant();
        runs.merge(
                job, new Runs(now, null, null), (old, fresh) -> new Runs(now, old.lastFailedAt(), old.lastFailure()));
    }

    public void failed(String job, Throwable failure) {
        Instant now = clock.instant();
        String kind = failure == null
                ? "Unknown"
                : failure.getClass().getSimpleName().isEmpty()
                        ? failure.getClass().getName()
                        : failure.getClass().getSimpleName();
        runs.merge(job, new Runs(null, now, kind), (old, fresh) -> new Runs(old.lastSucceededAt(), now, kind));
    }

    public Optional<Runs> of(String job) {
        return Optional.ofNullable(runs.get(job));
    }
}
