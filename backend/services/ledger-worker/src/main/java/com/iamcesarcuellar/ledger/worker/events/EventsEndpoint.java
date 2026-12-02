package com.iamcesarcuellar.ledger.worker.events;

import com.iamcesarcuellar.ledger.ledger.projection.MovementProjection;
import com.iamcesarcuellar.ledger.ledger.projection.MovementRepository.Fingerprint;
import com.iamcesarcuellar.ledger.ledger.projection.MovementRepository.State;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.actuate.endpoint.annotation.ReadOperation;
import org.springframework.boot.actuate.endpoint.annotation.Selector;
import org.springframework.boot.actuate.endpoint.annotation.WriteOperation;

/**
 * The operations of the events (ADR 83), on the worker's management endpoint {@code /actuator/events}, reached only from
 * inside the stack and with the worker's operations token (ADR 178; make targets run them in the worker's container):
 *
 * <ul>
 *   <li>{@code GET /actuator/events}: the consumers, the projection's state and the drills;</li>
 *   <li>{@code GET /actuator/events/fingerprint/all} or {@code /fingerprint/<instant>}: the projection's fingerprint,
 *       of every movement or of those of entries recorded before the instant;</li>
 *   <li>{@code POST /actuator/events/rebuild/movements-projection/now}: rebuild the projection from the start of its topic;</li>
 *   <li>{@code POST /actuator/events/reprocess/<consumer>/all}: reprocess the consumer's failed topic;</li>
 *   <li>{@code POST /actuator/events/drill/<consumer>/on|off|<organization>}: switch a drill (local stack only).</li>
 * </ul>
 */
@Endpoint(id = "events")
class EventsEndpoint {

    private final ConsumerRuntime runtime;
    private final MovementProjection projection;
    private final Drills drills;

    EventsEndpoint(ConsumerRuntime runtime, MovementProjection projection, Drills drills) {
        this.runtime = runtime;
        this.projection = projection;
        this.drills = drills;
    }

    @ReadOperation
    public Map<String, Object> status() {
        Map<String, Object> answer = new LinkedHashMap<>();
        List<Map<String, Object>> consumers = runtime.definitions().stream()
                .map(definition -> {
                    Map<String, Object> consumer = new LinkedHashMap<>();
                    consumer.put("name", definition.name());
                    consumer.put("group", definition.groupId());
                    consumer.put("topics", definition.sourceTopics());
                    consumer.put("failedTopic", definition.failedTopic());
                    consumer.put("rebuildRequested", runtime.rebuildPending(definition.name()));
                    consumer.put(
                            "drill",
                            drills.of(definition.name())
                                    .map(drill -> drill.organizationId() == null
                                            ? "all"
                                            : drill.organizationId().toString())
                                    .orElse("off"));
                    return consumer;
                })
                .toList();
        answer.put("consumers", consumers);
        State state = projection.state();
        Map<String, Object> movements = new LinkedHashMap<>();
        movements.put("status", state.status());
        movements.put("generation", state.generation());
        movements.put("rebuildStartedAt", state.rebuildStartedAt());
        movements.put("rebuildFinishedAt", state.rebuildFinishedAt());
        answer.put("movementsProjection", movements);
        answer.put("drillsEnabled", drills.enabled());
        return answer;
    }

    @ReadOperation
    public Map<String, Object> read(@Selector String what, @Selector String argument) {
        if (!"fingerprint".equals(what)) {
            throw new IllegalArgumentException("Read fingerprint/all or fingerprint/<instant>");
        }
        Instant before = "all".equals(argument) ? null : instant(argument);
        Fingerprint fingerprint = projection.fingerprint(before);
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("projection", "movements");
        answer.put("before", before);
        answer.put("movements", fingerprint.movements());
        answer.put("sha256", fingerprint.sha256());
        answer.put("status", projection.state().status());
        return answer;
    }

    @WriteOperation
    public Map<String, Object> operate(@Selector String action, @Selector String target, @Selector String argument) {
        Map<String, Object> answer = new LinkedHashMap<>();
        answer.put("action", action);
        answer.put("consumer", target);
        switch (action) {
            case "rebuild" -> {
                if (!MovementProjection.CONSUMER.equals(target)) {
                    throw new IllegalArgumentException("Only " + MovementProjection.CONSUMER + " is rebuilt");
                }
                runtime.rebuild(target);
                answer.put(
                        "result", "requested: the consumer rebuilds on its own thread; GET /actuator/events shows it");
            }
            case "reprocess" -> answer.put("result", runtime.reprocess(target));
            case "drill" -> {
                var _ = runtime.definitions().stream()
                        .filter(definition -> definition.name().equals(target))
                        .findFirst()
                        .orElseThrow(() -> new IllegalArgumentException("No consumer is called " + target));
                switch (argument) {
                    case "off" -> drills.off(target);
                    case "on" -> drills.on(target, null);
                    default -> drills.on(target, UUID.fromString(argument));
                }
                answer.put(
                        "result",
                        drills.of(target)
                                .map(drill -> drill.organizationId() == null
                                        ? "on for every event"
                                        : "on for " + drill.organizationId())
                                .orElse("off"));
            }
            default -> throw new IllegalArgumentException("Actions: rebuild, reprocess, drill");
        }
        return answer;
    }

    private static Instant instant(String value) {
        try {
            return Instant.parse(value);
        } catch (DateTimeParseException malformed) {
            throw new IllegalArgumentException("Not an ISO 8601 instant: " + value);
        }
    }
}
