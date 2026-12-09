package com.iamcesarcuellar.ledger.api.health;

import com.iamcesarcuellar.ledger.common.invariants.Invariant;
import com.iamcesarcuellar.ledger.common.invariants.InvariantResult;
import com.iamcesarcuellar.ledger.common.invariants.InvariantStatus;
import com.iamcesarcuellar.ledger.common.invariants.InvariantStore;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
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
            long staleAfterSeconds,
            long outboxAttentionSeconds,
            long outboxBadSeconds,
            long consumerAttentionLag,
            long consumerBadLag,
            long jobAttentionSeconds,
            long jobBadSeconds) {}

    /** What waits in the outbox: how many events, and since when the oldest; read now. */
    public record OutboxResponse(
            String state,
            long pending,
            Instant oldestPendingAt,
            double oldestPendingAgeSeconds,
            Instant measuredAt,
            boolean stale) {}

    /** One partition of a topic a consumer reads. */
    public record PartitionResponse(String topic, int partition, long committedOffset, long endOffset, long lag) {}

    /**
     * A consumer: {@code lag} events of its topics it has not read yet, {@code retrying} events that wait in its retry
     * topics, and {@code failed} events in its failed topic that were not reprocessed; measured at {@code measuredAt}.
     */
    public record ConsumerResponse(
            String consumer,
            String state,
            long lag,
            long retrying,
            long failed,
            Instant measuredAt,
            boolean stale,
            List<PartitionResponse> partitions) {}

    /** A projection: ready, or rebuilding from the start of its topic, and its generation. */
    public record ProjectionResponse(
            String name,
            String state,
            String status,
            int generation,
            Instant rebuildStartedAt,
            Instant rebuildFinishedAt,
            Instant measuredAt) {}

    /**
     * A background job: whether it is switched on, when it last finished well and last failed (the class of the failure),
     * what it has pending and since when the oldest, other counts that tell more, and when the worker measured it.
     */
    public record JobResponse(
            String job,
            String state,
            boolean enabled,
            Instant lastSucceededAt,
            Instant lastFailedAt,
            String lastFailure,
            long pending,
            Instant oldestPendingAt,
            double oldestPendingAgeSeconds,
            Map<String, Long> details,
            Instant measuredAt,
            boolean stale) {}

    /**
     * The active organization's invariants, by their last results: how many rules fail and cannot be evaluated now. Named
     * apart from the invariants' own answer, whose schema has other members (ADR 286).
     */
    @Schema(name = "HealthInvariantsResponse")
    public record InvariantsResponse(
            UUID organizationId,
            String state,
            int rules,
            long holding,
            long failing,
            long notEvaluable,
            long notEvaluated,
            Instant evaluatedAt) {}

    public record HealthResponse(
            String state,
            Instant checkedAt,
            ThresholdsResponse thresholds,
            OutboxResponse outbox,
            List<ConsumerResponse> consumers,
            List<ProjectionResponse> projections,
            List<JobResponse> jobs,
            InvariantsResponse invariants) {}

    private final SystemHealth system;
    private final InvariantStore invariants;
    private final Clock clock;

    public HealthController(SystemHealth system, InvariantStore invariants, Clock clock) {
        this.system = system;
        this.invariants = invariants;
        this.clock = clock;
    }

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
