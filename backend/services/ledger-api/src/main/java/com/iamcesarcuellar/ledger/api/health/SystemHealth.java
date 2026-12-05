package com.iamcesarcuellar.ledger.api.health;

import com.iamcesarcuellar.ledger.api.health.HealthController.ConsumerResponse;
import com.iamcesarcuellar.ledger.api.health.HealthController.JobResponse;
import com.iamcesarcuellar.ledger.api.health.HealthController.OutboxResponse;
import com.iamcesarcuellar.ledger.api.health.HealthController.PartitionResponse;
import com.iamcesarcuellar.ledger.api.health.HealthController.ProjectionResponse;
import com.iamcesarcuellar.ledger.api.health.HealthController.ThresholdsResponse;
import com.iamcesarcuellar.ledger.common.events.ConsumerLagStore;
import com.iamcesarcuellar.ledger.common.events.ConsumerLagStore.PartitionLag;
import com.iamcesarcuellar.ledger.common.events.EventCatalog;
import com.iamcesarcuellar.ledger.common.events.OutboxStore;
import com.iamcesarcuellar.ledger.common.events.OutboxStore.Status;
import com.iamcesarcuellar.ledger.common.jobs.JobStatusStore;
import com.iamcesarcuellar.ledger.common.jobs.JobStatusStore.JobStatus;
import com.iamcesarcuellar.ledger.ledger.projection.MovementProjection;
import com.iamcesarcuellar.ledger.ledger.projection.MovementRepository.State;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The system-wide part of the health (ADR 116), computed in one place: the outbox, the consumers, the projections and the
 * background jobs, each with its state by the configured thresholds. The panel reads it through {@code GET
 * /api/v1/health}, and the dashboards through the gauge {@code ledger.health.state}, which {@link HealthMetrics} takes
 * from the same computation (ADR 218): both say the same because both read this.
 */
@Component
public class SystemHealth {

    /** The parts of the system and their states, as measured at one instant. */
    public record Parts(
            OutboxResponse outbox,
            List<ConsumerResponse> consumers,
            List<ProjectionResponse> projections,
            List<JobResponse> jobs) {}

    private final OutboxStore outbox;
    private final ConsumerLagStore lags;
    private final MovementProjection projection;
    private final JobStatusStore jobs;
    private final ThresholdsResponse thresholds;

    public SystemHealth(
            OutboxStore outbox,
            ConsumerLagStore lags,
            MovementProjection projection,
            JobStatusStore jobs,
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
        this.thresholds = new ThresholdsResponse(
                staleAfter.toSeconds(),
                outboxAttention.toSeconds(),
                outboxBad.toSeconds(),
                consumerAttention,
                consumerBad,
                jobAttention.toSeconds(),
                jobBad.toSeconds());
    }

    public ThresholdsResponse thresholds() {
        return thresholds;
    }

    @Transactional(readOnly = true)
    public Parts measure(Instant now) {
        Status waiting = outbox.status();
        double outboxAge = age(waiting.oldestPendingAt(), now);
        String outboxState = waiting.pending() == 0
                ? "ok"
                : outboxAge >= thresholds.outboxBadSeconds()
                        ? "bad"
                        : outboxAge >= thresholds.outboxAttentionSeconds() ? "attention" : "ok";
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
        return new Parts(outboxResponse, consumers, projections, jobResponses);
    }

    private boolean stale(Instant measuredAt, Instant now) {
        return measuredAt == null || age(measuredAt, now) > thresholds.staleAfterSeconds();
    }

    static double age(Instant at, Instant now) {
        return at == null ? 0 : Math.max(0, Duration.between(at, now).toMillis() / 1000.0);
    }
}
