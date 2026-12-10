package com.iamcesarcuellar.ledger.api.health;

import com.iamcesarcuellar.ledger.common.invariants.Invariant;
import com.iamcesarcuellar.ledger.common.invariants.InvariantResult;
import com.iamcesarcuellar.ledger.common.invariants.InvariantStatus;
import com.iamcesarcuellar.ledger.common.invariants.InvariantStore;
import com.iamcesarcuellar.ledger.common.problem.ApiProblems;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The system's health (ADR 116): what waits in the outbox, read now; how far behind each consumer is and where each
 * projection stands; and every background job as the worker last measured it, whether it is switched on, when it last
 * finished well, what it has pending and the age of the oldest. Each figure says when it was measured, and one older than
 * {@code ledger.health.stale-after} is marked as old (the worker down, for instance) instead of passing for a figure of
 * now. Each part carries a state, {@code ok}, {@code attention} or {@code bad}, by thresholds that are properties: operating
 * limits of this stack, not performance figures. These figures are the whole system's, counts and ages over every
 * organization, never one organization's data: the outbox, Kafka's offsets and the jobs are not kept per organization
 * (ADR 85). The invariants beside them are the active organization's own. Answering never waits for Kafka or the worker.
 */
@RestController
@RequestMapping("/api/v1/health")
public class HealthController {

    /** The thresholds of the states, as configured. */
    public record ThresholdsResponse(
            @Schema(
                    description = "How old a measurement may be, in seconds, before it is marked as old: 60 "
                            + "unless configured otherwise.")
            long staleAfterSeconds,

            @Schema(
                    description = "How long the oldest event may wait in the outbox, in seconds, before the "
                            + "outbox asks for attention: 30 unless configured otherwise.")
            long outboxAttentionSeconds,

            @Schema(
                    description = "How long the oldest event may wait in the outbox, in seconds, before the "
                            + "outbox is bad: 120 unless configured otherwise.")
            long outboxBadSeconds,

            @Schema(
                    description = "The lag, in events, from which a consumer asks for attention: 100 unless "
                            + "configured otherwise.")
            long consumerAttentionLag,

            @Schema(
                    description =
                            "The lag, in events, from which a consumer is bad: 1,000 unless configured " + "otherwise.")
            long consumerBadLag,

            @Schema(
                    description = "How long, in seconds, a job's oldest pending item may wait, or the job go "
                            + "without finishing well, before it asks for attention: 120 unless configured "
                            + "otherwise.")
            long jobAttentionSeconds,

            @Schema(
                    description = "How long, in seconds, a job's oldest pending item may wait, or a job "
                            + "that is switched on go without finishing well, before it is bad: 600 unless "
                            + "configured otherwise.")
            long jobBadSeconds) {}

    /** What waits in the outbox: how many events, and since when the oldest; read now. */
    public record OutboxResponse(
            @Schema(
                    description = "The outbox's state. `ok`: nothing waits, or the oldest event has waited "
                            + "less than `outboxAttentionSeconds`; `attention`: it has waited at least that "
                            + "long; `bad`: it has waited at least `outboxBadSeconds`.",
                    allowableValues = {"ok", "attention", "bad"})
            String state,

            @Schema(description = "How many events wait to be published, of every organization.")
            long pending,

            @Schema(description = "When the oldest of them was written; null when none waits.")
            Instant oldestPendingAt,

            @Schema(
                    description = "How long the oldest of them has waited, in seconds to the millisecond; 0 "
                            + "when none waits.")
            double oldestPendingAgeSeconds,

            @Schema(description = "When the outbox was read: now.")
            Instant measuredAt,

            @Schema(description = "Always false: the outbox is read now, never from an old measurement.")
            boolean stale) {}

    /** One partition of a topic a consumer reads. */
    public record PartitionResponse(
            @Schema(description = "The topic's name.") String topic,

            @Schema(description = "The partition's number in the topic, from 0.")
            int partition,

            @Schema(description = "The offset the consumer has committed in the partition.")
            long committedOffset,

            @Schema(description = "The partition's end offset when it was measured.")
            long endOffset,

            @Schema(description = "`endOffset` minus `committedOffset`, never below 0.")
            long lag) {}

    /**
     * A consumer: {@code lag} events of its topics it has not read yet, {@code retrying} events that wait in its retry
     * topics, and {@code failed} events in its failed topic that were not reprocessed; measured at {@code measuredAt}.
     */
    public record ConsumerResponse(
            @Schema(description = "The consumer's name.") String consumer,

            @Schema(
                    description = "The consumer's state. `ok`: none of the below; `attention`: its lag "
                            + "reaches `consumerAttentionLag`, or events wait in its retry topics; `bad`: its "
                            + "measurement is old, an event waits in its failed topic, or its lag reaches "
                            + "`consumerBadLag`.",
                    allowableValues = {"ok", "attention", "bad"})
            String state,

            @Schema(description = "How many events of its topics it has not committed yet, over all their partitions.")
            long lag,

            @Schema(description = "How many events wait in its retry topics.")
            long retrying,

            @Schema(description = "How many events wait in its failed topic, not reprocessed yet.")
            long failed,

            @Schema(description = "When the oldest measurement of its partitions was taken.")
            Instant measuredAt,

            @Schema(description = "Whether its measurement is old: older than `staleAfterSeconds`.")
            boolean stale,

            @Schema(description = "The partitions it reads, by topic and partition number.")
            List<PartitionResponse> partitions) {}

    /** A projection: ready, or rebuilding from the start of its topic, and its generation. */
    public record ProjectionResponse(
            @Schema(description = "The projection's name; `movements` is the only one.")
            String name,

            @Schema(
                    description = "The projection's state. `ok`: no rebuild runs; `attention`: a rebuild runs.",
                    allowableValues = {"ok", "attention"})
            String state,

            @Schema(
                    description = "Where the projection stands. `ready`: no rebuild runs; `rebuilding`: it is "
                            + "being rebuilt from the start of its topic.",
                    allowableValues = {"ready", "rebuilding"})
            String status,

            @Schema(description = "How many rebuilds of the projection have started: 0 before the first.")
            int generation,

            @Schema(description = "When the last rebuild started; null before the first.")
            Instant rebuildStartedAt,

            @Schema(description = "When the last rebuild finished; null while one runs, and before the first.")
            Instant rebuildFinishedAt,

            @Schema(description = "When the projection's state was read: now.")
            Instant measuredAt) {}

    /**
     * A background job: whether it is switched on, when it last finished well and last failed (the class of the failure),
     * what it has pending and since when the oldest, other counts that tell more, and when the worker measured it.
     */
    public record JobResponse(
            @Schema(description = "The job's name.") String job,

            @Schema(
                    description = "The job's state. `ok`: none of the below; `attention`: it is switched "
                            + "off, its last run failed, or its oldest pending item has waited, or it has "
                            + "gone without finishing well, for `jobAttentionSeconds`; `bad`: its measurement "
                            + "is old, its oldest pending item has waited `jobBadSeconds`, or, switched on, "
                            + "it has gone that long without finishing well.",
                    allowableValues = {"ok", "attention", "bad"})
            String state,

            @Schema(description = "Whether the job is switched on.")
            boolean enabled,

            @Schema(description = "When the job last finished well; null if it never did.")
            Instant lastSucceededAt,

            @Schema(description = "When the job last failed; null if it never did.")
            Instant lastFailedAt,

            @Schema(
                    description = "The name of the class of the job's last failure, without its package (an "
                            + "anonymous class keeps it, and a failure with no exception is `Unknown`); "
                            + "null if it never failed.")
            String lastFailure,

            @Schema(description = "How many items wait for the job.")
            long pending,

            @Schema(description = "Since when the oldest of them waits; null when none waits.")
            Instant oldestPendingAt,

            @Schema(
                    description = "How long the oldest of them has waited, in seconds to the millisecond; 0 "
                            + "when none waits.")
            double oldestPendingAgeSeconds,

            @Schema(description = "Other counts of the job, by name.")
            Map<String, Long> details,

            @Schema(description = "When the job was last measured.")
            Instant measuredAt,

            @Schema(description = "Whether the measurement is old: older than `staleAfterSeconds`.")
            boolean stale) {}

    /**
     * The active organization's invariants, by their last results: how many rules fail and cannot be evaluated now. Named
     * apart from the invariants' own answer, whose schema has other members (ADR 286).
     */
    @Schema(name = "HealthInvariantsResponse")
    public record InvariantsResponse(
            @Schema(description = "The organization's identifier.")
            UUID organizationId,

            @Schema(
                    description = "The state of the organization's invariants. `ok`: every rule holds; "
                            + "`attention`: none fails, but one could not be evaluated, or was never "
                            + "evaluated; `bad`: at least one fails.",
                    allowableValues = {"ok", "attention", "bad"})
            String state,

            @Schema(description = "How many rules there are: 9.")
            int rules,

            @Schema(description = "How many rules held at their last evaluation.")
            long holding,

            @Schema(description = "How many rules failed at their last evaluation.")
            long failing,

            @Schema(description = "How many rules could not be evaluated at their last evaluation.")
            long notEvaluable,

            @Schema(description = "How many rules were never evaluated for the organization.")
            long notEvaluated,

            @Schema(description = "When the latest of those results was evaluated; null before the first evaluation.")
            Instant evaluatedAt) {}

    public record HealthResponse(
            @Schema(
                    description = "The worst of the parts' states, the invariants' included when they are "
                            + "shown. `ok`: every part is ok; `attention`: a part asks for attention and none "
                            + "is bad; `bad`: a part is bad.",
                    allowableValues = {"ok", "attention", "bad"})
            String state,

            @Schema(description = "When the health was read.")
            Instant checkedAt,

            @Schema(description = "The thresholds the states are set by, as configured.")
            ThresholdsResponse thresholds,

            @Schema(description = "What waits in the outbox, read now.")
            OutboxResponse outbox,

            @Schema(description = "The consumers, as last measured, by name.")
            List<ConsumerResponse> consumers,

            @Schema(description = "The projections: only `movements`.")
            List<ProjectionResponse> projections,

            @Schema(description = "The background jobs, as last measured, by name.")
            List<JobResponse> jobs,

            @Schema(
                    description = "The organization's invariants, by their last results; null for a caller "
                            + "who may not see invariants.")
            InvariantsResponse invariants) {}

    private final SystemHealth system;
    private final InvariantStore invariants;
    private final Clock clock;

    public HealthController(SystemHealth system, InvariantStore invariants, Clock clock) {
        this.system = system;
        this.invariants = invariants;
        this.clock = clock;
    }

    @Operation(
            summary = "Reads the health of the system",
            description = "Reads what waits in the outbox now, how far behind each consumer is as last measured, "
                    + "where the movements projection stands, and each background job as last measured. Each part "
                    + "has a state, `ok`, `attention` or `bad`; those of the outbox, the consumers and the jobs come "
                    + "from thresholds that are settings, and a measurement older than the stale threshold is marked "
                    + "as old instead of passing for a figure of now. These figures are counts and ages over every "
                    + "organization, never one organization's data; only the invariants, shown to a caller who may "
                    + "see them, are the organization's own. Answering never waits for Kafka or for the worker.")
    @ApiProblems({})
    @GetMapping
    @Transactional(readOnly = true)
    @RequiresPermission(Permission.EVENTS_VIEW)
    public HealthResponse health(ActiveOrganization active) {
        active.require(Permission.EVENTS_VIEW);
        Instant now = clock.instant();
        SystemHealth.Parts parts = system.measure(now);
        List<String> states = new ArrayList<>();
        states.add(parts.outbox().state());
        parts.consumers().forEach(consumer -> states.add(consumer.state()));
        parts.projections().forEach(projection -> states.add(projection.state()));
        parts.jobs().forEach(job -> states.add(job.state()));

        InvariantsResponse invariantsResponse = null;
        if (active.can(Permission.INVARIANTS_VIEW)) {
            List<InvariantResult> results = invariants.results(active.organizationId());
            long failing = results.stream()
                    .filter(result -> result.status() == InvariantStatus.FAILS)
                    .count();
            long notEvaluable = results.stream()
                    .filter(result -> result.status() == InvariantStatus.NOT_EVALUABLE)
                    .count();
            long holding = results.stream()
                    .filter(result -> result.status() == InvariantStatus.HOLDS)
                    .count();
            long notEvaluated = (long) Invariant.values().length - results.size();
            Instant evaluatedAt = results.stream()
                    .map(InvariantResult::evaluatedAt)
                    .max(Instant::compareTo)
                    .orElse(null);
            String invariantState = failing > 0 ? "bad" : notEvaluable > 0 || notEvaluated > 0 ? "attention" : "ok";
            states.add(invariantState);
            invariantsResponse = new InvariantsResponse(
                    active.organizationId(),
                    invariantState,
                    Invariant.values().length,
                    holding,
                    failing,
                    notEvaluable,
                    notEvaluated,
                    evaluatedAt);
        }

        String overall = states.contains("bad") ? "bad" : states.contains("attention") ? "attention" : "ok";
        return new HealthResponse(
                overall,
                now,
                system.thresholds(),
                parts.outbox(),
                parts.consumers(),
                parts.projections(),
                parts.jobs(),
                invariantsResponse);
    }
}
