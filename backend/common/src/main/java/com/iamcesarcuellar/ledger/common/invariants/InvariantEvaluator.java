package com.iamcesarcuellar.ledger.common.invariants;

import com.iamcesarcuellar.ledger.common.ids.Ids;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.LockSupport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Evaluates the invariants of an organization (ADR 115): every rule of the list, each in a read-only snapshot of its own
 * (repeatable read, so the figures a rule compares belong to one moment; read-only, so no row is ever locked and the money
 * path never waits for it), joining the parts its modules check. An evaluation claims its organization: while the claim
 * holds, whoever finds one running is told so and does not start another. A claim older than its limit is taken as
 * abandoned, so an evaluation that outlives it may have a second beside it, which then holds the claim (ADR 229, 294).
 * The results are kept with the history of failures, counted in the metrics and logged when a rule begins to fail or
 * recovers. Nothing here repairs what a rule finds.
 */
public class InvariantEvaluator {

    private static final Logger log = LoggerFactory.getLogger(InvariantEvaluator.class);

    /** What asked for an evaluation. */
    public enum Trigger {
        JOB,
        REQUEST,
        COMMAND;

        public String code() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** What an attempt to evaluate came to. */
    public sealed interface Attempt permits Done, Busy, StillRunning {}

    /** The evaluation ran: every rule's result. */
    public record Done(
            UUID organizationId, Instant startedAt, Instant finishedAt, String trigger, List<InvariantResult> results)
            implements Attempt {

        public boolean failing() {
            return results.stream().anyMatch(result -> result.status() == InvariantStatus.FAILS);
        }
    }

    /** Another evaluation of the organization was running; none was started. */
    public record Busy(UUID organizationId, Instant runningSince, String trigger) implements Attempt {}

    /** The evaluation started and did not finish within the wait; it goes on and keeps its results when it ends. */
    public record StillRunning(UUID organizationId, Instant startedAt) implements Attempt {}

    private final Map<Invariant, Map<String, InvariantCheck>> checks = new EnumMap<>(Invariant.class);
    private final InvariantStore store;
    private final JdbcClient jdbc;
    private final TransactionTemplate snapshot;
    private final TransactionTemplate writes;
    private final InvariantSettings settings;
    private final MeterRegistry meters;
    private final ObservationRegistry observations;
    private final Clock clock;
    private final ExecutorService background = Executors.newVirtualThreadPerTaskExecutor();

    /**
     * How long the shutdown waits for the evaluations this process runs before it releases their claims (ADR 229):
     * little of the room a stopping instance has, which its web server and its consumers share.
     */
    static final Duration SHUTDOWN_WAIT = Duration.ofSeconds(5);

    /** An evaluation this process is running: what asked for it, and the instant of its claim. */
    private record Claim(Trigger trigger, Instant since) {}

    /** The evaluations this process is running, by organization. */
    private final Map<UUID, Claim> evaluating = new ConcurrentHashMap<>();

    public InvariantEvaluator(
            List<InvariantCheck> parts,
            InvariantStore store,
            JdbcClient jdbc,
            PlatformTransactionManager transactions,
            InvariantSettings settings,
            MeterRegistry meters,
            ObservationRegistry observations,
            Clock clock) {
        for (InvariantCheck part : parts) {
            if (!part.invariant().parts().contains(part.part())) {
                throw new IllegalStateException(part.invariant().code() + " has no part " + part.part());
            }
            Map<String, InvariantCheck> byPart =
                    checks.computeIfAbsent(part.invariant(), invariant -> new LinkedHashMap<>());
            if (byPart.putIfAbsent(part.part(), part) != null) {
                throw new IllegalStateException(part.invariant().code() + " has two checks of " + part.part());
            }
        }
        this.store = store;
        this.jdbc = jdbc;
        this.snapshot = new TransactionTemplate(transactions);
        this.snapshot.setReadOnly(true);
        this.snapshot.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        this.snapshot.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.writes = new TransactionTemplate(transactions);
        this.writes.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.settings = settings;
        this.meters = meters;
        this.observations = observations;
        this.clock = clock;
    }

    /** Evaluates the organization now, unless an evaluation of it is running: then it says since when. */
    public Attempt evaluate(UUID organizationId, Trigger trigger) {
        Instant started = clock.instant();
        Optional<InvariantStore.Running> running = writes.execute(
                status -> store.claim(organizationId, trigger.code(), started, started.minus(settings.lease())));
        if (running != null && running.isPresent()) {
            count(trigger, "busy");
            return new Busy(organizationId, running.get().since(), running.get().trigger());
        }
        Claim claim = new Claim(trigger, started);
        evaluating.put(organizationId, claim);
        boolean released = false;
        try {
            long position = writes.execute(status -> store.newestPosition());
            List<InvariantResult> results = Observation.createNotStarted("ledger.invariants.evaluate", observations)
                    .contextualName("evaluate invariants")
                    .lowCardinalityKeyValue("trigger", trigger.code())
                    .observe(() -> run(organizationId, trigger, started));
            Instant finished = clock.instant().truncatedTo(java.time.temporal.ChronoUnit.MILLIS);
            InvariantStore.Changes changes = writes.execute(status -> {
                InvariantStore.Changes recorded =
                        store.record(organizationId, results, finished, () -> Ids.newId(finished));
                store.release(organizationId, started, finished, trigger.code(), position);
                return recorded;
            });
            released = true;
            report(organizationId, results, changes);
            Done done = new Done(organizationId, started, finished, trigger.code(), results);
            count(trigger, done.failing() ? "fails" : "holds");
            return done;
        } finally {
            evaluating.remove(organizationId, claim);
            if (!released) {
                writes.executeWithoutResult(
                        status -> store.release(organizationId, started, null, trigger.code(), null));
                count(trigger, "error");
            }
        }
    }

    /**
     * At shutdown, while the database is still open (Spring calls it as it destroys this bean, before the connections
     * it uses): waits a moment for the evaluations this process runs, then releases the claim of each one still running.
     * Without it, an instance that stops in the middle of an evaluation, as the version a change replaces does, leaves
     * the organization claimed until the lease runs out, five minutes (ADR 229).
     */
    public void close() {
        releaseRunning(SHUTDOWN_WAIT);
        background.shutdownNow();
    }

    /**
     * Waits at most {@code wait} for the evaluations this process runs, then releases the claim of each one still
     * running, which goes on until the process ends. Another instance may evaluate the organization at once: two
     * evaluations at once are allowed (ADR 223).
     */
    public void releaseRunning(Duration wait) {
        long deadline = System.nanoTime() + wait.toNanos();
        while (!evaluating.isEmpty() && deadline - System.nanoTime() > 0) {
            LockSupport.parkNanos(Duration.ofMillis(50).toNanos());
        }
        for (Map.Entry<UUID, Claim> evaluation : Map.copyOf(evaluating).entrySet()) {
            try {
                Claim claim = evaluation.getValue();
                writes.executeWithoutResult(status -> store.release(
                        evaluation.getKey(),
                        claim.since(),
                        null,
                        claim.trigger().code(),
                        null));
                log.warn(
                        "The evaluation of the invariants of organization {} was still running at shutdown: its claim is"
                                + " released, and another instance may evaluate the organization at once",
                        evaluation.getKey());
            } catch (RuntimeException failed) {
                log.error(
                        "The claim of the evaluation of the invariants of organization {} could not be released at"
                                + " shutdown, and is taken again when its lease runs out: {}",
                        evaluation.getKey(),
                        failed.toString());
            }
        }
    }

    /**
     * Evaluates the organization, waiting at most {@code wait} for the result: the API's evaluation on request. When it
     * takes longer, it goes on in the background and keeps its results; the caller reads them later.
     */
    public Attempt evaluateWithin(UUID organizationId, Trigger trigger, Duration wait) {
        Instant started = clock.instant();
        CompletableFuture<Attempt> attempt =
                CompletableFuture.supplyAsync(() -> evaluate(organizationId, trigger), background);
        try {
            return attempt.get(wait.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException late) {
            return new StillRunning(organizationId, started);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return new StillRunning(organizationId, started);
        } catch (ExecutionException failed) {
            if (failed.getCause() instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalStateException(failed.getCause());
        }
    }

    /** The organization's last results and what its last evaluation was. */
    public InvariantStore.LastEvaluation last(UUID organizationId) {
        return store.last(organizationId);
    }

    private List<InvariantResult> run(UUID organizationId, Trigger trigger, Instant started) {
        CheckContext context = new CheckContext(
                started,
                settings.exampleLimit(),
                started.minus(settings.outboxRetention()).plus(settings.horizonMargin()));
        List<InvariantResult> results = new ArrayList<>();
        for (Invariant invariant : Invariant.values()) {
            Outcome outcome;
            try {
                outcome = snapshot.execute(status -> {
                    jdbc.sql("SELECT set_config('statement_timeout', :timeout, true)")
                            .param("timeout", settings.statementTimeout().toMillis() + "ms")
                            .query(String.class)
                            .single();
                    Map<String, Outcome> parts = new LinkedHashMap<>();
                    for (String part : invariant.parts()) {
                        InvariantCheck check =
                                checks.getOrDefault(invariant, Map.of()).get(part);
                        parts.put(
                                part,
                                check == null
                                        ? Outcome.notEvaluable("part_missing", Map.of())
                                        : check.check(organizationId, context));
                    }
                    return Outcome.join(parts, settings.exampleLimit());
                });
            } catch (RuntimeException failed) {
                log.error(
                        "The invariant {} could not be checked in organization {}",
                        invariant.code(),
                        organizationId,
                        failed);
                outcome = Outcome.notEvaluable("check_error", Map.of());
            }
            results.add(InvariantResult.of(invariant, outcome, clock.instant(), trigger.code()));
        }
        return results;
    }

    private void report(UUID organizationId, List<InvariantResult> results, InvariantStore.Changes changes) {
        for (InvariantResult result : results) {
            Counter.builder("ledger.invariants.results")
                    .description("Results of the invariants' rules, by rule and status: holds, fails or not_evaluable")
                    .tag("invariant", result.invariant().code())
                    .tag("status", result.status().code())
                    .register(meters)
                    .increment();
            if (changes.opened().contains(result.invariant())) {
                log.warn(
                        "The invariant {} fails in organization {}: {} (examples: {})",
                        result.invariant().code(),
                        organizationId,
                        result.figures(),
                        result.examples());
            } else if (result.status() == InvariantStatus.FAILS) {
                log.warn(
                        "The invariant {} still fails in organization {}: {}",
                        result.invariant().code(),
                        organizationId,
                        result.figures());
            }
            if (changes.recovered().contains(result.invariant())) {
                log.info(
                        "The invariant {} holds again in organization {}: {}",
                        result.invariant().code(),
                        organizationId,
                        result.figures());
            }
        }
    }

    private void count(Trigger trigger, String outcome) {
        Counter.builder("ledger.invariants.evaluations")
                .description(
                        "Evaluations of an organization's invariants, by trigger and outcome: holds (every rule holds "
                                + "or cannot be evaluated now), fails (at least one fails), busy (another was running) or error")
                .tag("trigger", trigger.code())
                .tag("outcome", outcome)
                .register(meters)
                .increment();
    }
}
