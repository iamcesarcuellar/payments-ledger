package com.iamcesarcuellar.ledger.api.events;

import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.common.events.ConsumerLagStore;
import com.iamcesarcuellar.ledger.common.events.ConsumerLagStore.PartitionLag;
import com.iamcesarcuellar.ledger.common.events.EventCatalog;
import com.iamcesarcuellar.ledger.common.events.OutboxStore;
import com.iamcesarcuellar.ledger.common.events.OutboxStore.Status;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.ledger.projection.MovementProjection;
import com.iamcesarcuellar.ledger.ledger.projection.MovementRepository.State;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * How the events are flowing (ADR 85): what waits in the outbox, read now, and how far behind each consumer is, as the
 * worker measured it last. Answering never waits for Kafka. These figures are the system's, over every organization:
 * the outbox and Kafka's offsets are not kept per organization.
 */
@RestController
@RequestMapping("/api/v1/events")
public class EventStatusController {

    /** What waits in the outbox: how many events, and since when the oldest. */
    public record OutboxResponse(long pending, Instant oldestPendingAt, double oldestPendingAgeSeconds, Instant checkedAt) {
    }

    /** One partition of a topic a consumer reads. */
    public record PartitionResponse(String topic, int partition, long committedOffset, long endOffset, long lag) {
    }

    /**
     * A consumer: {@code lag} events of its topics it has not read yet, {@code retrying} events that wait in its retry
     * topics, and {@code failed} events in its failed topic that were not reprocessed; measured at {@code measuredAt}.
     */
    public record ConsumerResponse(String consumer, long lag, long retrying, long failed, Instant measuredAt,
            List<PartitionResponse> partitions) {
    }

    /** A projection: ready, or rebuilding from the start of its topic. */
    public record ProjectionResponse(String name, String status, int generation, Instant rebuildStartedAt,
            Instant rebuildFinishedAt) {
    }

    public record EventStatusResponse(OutboxResponse outbox, List<ConsumerResponse> consumers,
            List<ProjectionResponse> projections) {
    }

    private final OutboxStore outbox;
    private final ConsumerLagStore lags;
    private final MovementProjection projection;
    private final Clock clock;

    public EventStatusController(OutboxStore outbox, ConsumerLagStore lags, MovementProjection projection, Clock clock) {
        this.outbox = outbox;
        this.lags = lags;
        this.projection = projection;
        this.clock = clock;
    }

    @GetMapping("/status")
    @Transactional(readOnly = true)
    @RequiresPermission(Permission.EVENTS_VIEW)
    public EventStatusResponse status(ActiveOrganization active) {
        active.require(Permission.EVENTS_VIEW);
        Instant now = clock.instant();
        Status waiting = outbox.status();
        double age = waiting.oldestPendingAt() == null ? 0
                : Math.max(0, Duration.between(waiting.oldestPendingAt(), now).toMillis() / 1000.0);
        Map<String, List<PartitionLag>> byConsumer = new LinkedHashMap<>();
        for (PartitionLag lag : lags.all()) {
            byConsumer.computeIfAbsent(lag.consumer(), consumer -> new ArrayList<>()).add(lag);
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
            consumers.add(new ConsumerResponse(consumer, lag, retrying, failed, measuredAt, partitions.stream()
                    .map(partition -> new PartitionResponse(partition.topic(), partition.partition(),
                            partition.committedOffset(), partition.endOffset(), partition.lag()))
                    .toList()));
        });
        State state = projection.state();
        return new EventStatusResponse(new OutboxResponse(waiting.pending(), waiting.oldestPendingAt(), age, now), consumers,
                List.of(new ProjectionResponse("movements", state.status(), state.generation(), state.rebuildStartedAt(),
                        state.rebuildFinishedAt())));
    }
}
