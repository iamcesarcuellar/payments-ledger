package com.iamcesarcuellar.ledger.api.health;

import com.iamcesarcuellar.ledger.common.events.ConsumerLagStore;
import com.iamcesarcuellar.ledger.common.events.ConsumerLagStore.PartitionLag;
import com.iamcesarcuellar.ledger.common.events.EventCatalog;
import com.iamcesarcuellar.ledger.common.events.OutboxStore;
import com.iamcesarcuellar.ledger.common.events.OutboxStore.Status;
import com.iamcesarcuellar.ledger.common.invariants.Invariant;
import com.iamcesarcuellar.ledger.common.invariants.InvariantResult;
import com.iamcesarcuellar.ledger.common.invariants.InvariantStatus;
import com.iamcesarcuellar.ledger.common.invariants.InvariantStore;
import com.iamcesarcuellar.ledger.common.jobs.JobStatusStore;
import com.iamcesarcuellar.ledger.common.jobs.JobStatusStore.JobStatus;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.ledger.projection.MovementProjection;
import com.iamcesarcuellar.ledger.ledger.projection.MovementRepository.State;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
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

    /** The active organization's invariants, by their last results: how many rules fail and cannot be evaluated now. */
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

    private final OutboxStore outbox;
    private final ConsumerLagStore lags;
    private final MovementProjection projection;
    private final JobStatusStore jobs;
    private final InvariantStore invariants;
    private final Clock clock;
    private final ThresholdsResponse thresholds;

    public HealthController(
            OutboxStore outbox,
            ConsumerLagStore lags,
            MovementProjection projection,
            JobStatusStore jobs,
            InvariantStore invariants,
            Clock clock,
            @Value("${ledger.health.stale-after:PT1M}") Duration staleAfter,
            @Value("${ledger.health.outbox.attention-age:PT30S}") Duration outboxAttention,
            @Value("${ledger.health.outbox.bad-age:PT2M}") Duration outboxBad,
            @Value("${ledger.health.consumers.attention-lag:100}") long consumerAttention,
            @Value("${ledger.health.consumers.bad-lag:1000}") long consumerBad,
            @Value("${ledger.health.jobs.attention-age:PT2M}") Duration jobAttention,
            @Value("${ledger.health.jobs.bad-age:PT10M}") Duration jobBad) {
        this.outbox = outbox;
        this.lags = lags;
        this.projection = projection;
        this.jobs = jobs;
        this.invariants = invariants;
        this.clock = clock;
        this.thresholds = new ThresholdsResponse(
                staleAfter.toSeconds(),
                outboxAttention.toSeconds(),
                outboxBad.toSeconds(),
                consumerAttention,
                consumerBad,
                jobAttention.toSeconds(),
                jobBad.toSeconds());
    }

    @GetMapping
    @Transactional(readOnly = true)
    @RequiresPermission(Permission.EVENTS_VIEW)
    public HealthResponse health(ActiveOrganization active) {
        active.require(Permission.EVENTS_VIEW);
        Instant now = clock.instant();
        List<String> states = new ArrayList<>();

        Status waiting = outbox.status();
        double outboxAge = age(waiting.oldestPendingAt(), now);
        String outboxState = waiting.pending() == 0
                ? "ok"
                : outboxAge >= thresholds.outboxBadSeconds()
                        ? "bad"
                        : outboxAge >= thresholds.outboxAttentionSeconds() ? "attention" : "ok";
        states.add(outboxState);
        OutboxResponse outboxResponse =
                new OutboxResponse(outboxState, waiting.pending(), waiting.oldestPendingAt(), outboxAge, now, false);

        Map<String, List<PartitionLag>> byConsumer = new LinkedHashMap<>();
        for (PartitionLag lag : lags.all()) {
            byConsumer
                    .computeIfAbsent(lag.consumer(), consumer -> new ArrayList<>())
                    .add(lag);
        }
        List<ConsumerResponse> consumers = new ArrayList<>();
        byConsumer.forEach((consumer, partitions) -> {
            long lag = 0;
            long retrying = 0;
            long failed = 0;
            Instant measuredAt = null;
            for (PartitionLag partition : partitions) {
                if (EventCatalog.topic(partition.topic()).isPresent()) {
                    lag += partition.lag();
                } else if (partition.topic().endsWith(".failed")) {
                    failed += partition.lag();
                } else {
                    retrying += partition.lag();
                }
                if (measuredAt == null || partition.measuredAt().isBefore(measuredAt)) {
                    measuredAt = partition.measuredAt();
                }
            }
            boolean stale = stale(measuredAt, now);
            String state = stale || failed > 0 || lag >= thresholds.consumerBadLag()
                    ? "bad"
                    : lag >= thresholds.consumerAttentionLag() || retrying > 0 ? "attention" : "ok";
            states.add(state);
            consumers.add(new ConsumerResponse(
                    consumer,
                    state,
                    lag,
                    retrying,
                    failed,
                    measuredAt,
                    stale,
                    partitions.stream()
                            .map(partition -> new PartitionResponse(
                                    partition.topic(),
                                    partition.partition(),
                                    partition.committedOffset(),
                                    partition.endOffset(),
                                    partition.lag()))
                            .toList()));
        });

        State state = projection.state();
        String projectionState = state.rebuilding() ? "attention" : "ok";
        states.add(projectionState);
        List<ProjectionResponse> projections = List.of(new ProjectionResponse(
                "movements",
                projectionState,
                state.status(),
                state.generation(),
                state.rebuildStartedAt(),
                state.rebuildFinishedAt(),
                now));

        List<JobResponse> jobResponses = new ArrayList<>();
        for (JobStatus job : jobs.all()) {
            boolean stale = stale(job.measuredAt(), now);
            double pendingAge = job.pending() == 0 ? 0 : age(job.oldestPendingAt(), now);
            double sinceSuccess = job.lastSucceededAt() == null ? Double.MAX_VALUE : age(job.lastSucceededAt(), now);
            boolean failedLast = job.lastFailedAt() != null
                    && (job.lastSucceededAt() == null || job.lastFailedAt().isAfter(job.lastSucceededAt()));
            String jobState = stale
                            || pendingAge >= thresholds.jobBadSeconds()
                            || (job.enabled() && sinceSuccess >= thresholds.jobBadSeconds())
                    ? "bad"
                    : !job.enabled()
                                    || failedLast
                                    || pendingAge >= thresholds.jobAttentionSeconds()
                                    || sinceSuccess >= thresholds.jobAttentionSeconds()
                            ? "attention"
                            : "ok";
            states.add(jobState);
            jobResponses.add(new JobResponse(
                    job.job(),
                    jobState,
                    job.enabled(),
                    job.lastSucceededAt(),
                    job.lastFailedAt(),
                    job.lastFailure(),
                    job.pending(),
                    job.oldestPendingAt(),
                    pendingAge,
                    job.details(),
                    job.measuredAt(),
                    stale));
        }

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
                overall, now, thresholds, outboxResponse, consumers, projections, jobResponses, invariantsResponse);
    }

    private boolean stale(Instant measuredAt, Instant now) {
        return measuredAt == null || age(measuredAt, now) > thresholds.staleAfterSeconds();
    }

    private static double age(Instant at, Instant now) {
        return at == null ? 0 : Math.max(0, Duration.between(at, now).toMillis() / 1000.0);
    }
}
