package com.iamcesarcuellar.ledger.worker.events;

import com.iamcesarcuellar.ledger.common.events.ConsumedEvent;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Drill faults of the local stack (ADR 83): while one is on, a consumer refuses on purpose every event (or every event
 * of one organization) it would apply, as an effect that cannot be applied; the events go through the retry topics to
 * the failed topic, and the reprocess operation applies them once the drill is off. They exist only where
 * {@code ledger.events.consumers.drills} is true, and are switched through the worker's management endpoint.
 */
class Drills {

    /** A drill on a consumer: every event, or the events of one organization. */
    record Drill(UUID organizationId) {}

    private final boolean enabled;
    private final Map<String, Drill> active = new ConcurrentHashMap<>();

    Drills(boolean enabled) {
        this.enabled = enabled;
    }

    boolean enabled() {
        return enabled;
    }

    void on(String consumer, UUID organizationId) {
        if (!enabled) {
            throw new IllegalStateException("Drills are switched off in this worker");
        }
        active.put(consumer, new Drill(organizationId));
    }

    void off(String consumer) {
        active.remove(consumer);
    }

    Optional<Drill> of(String consumer) {
        return Optional.ofNullable(active.get(consumer));
    }

    /** Refuses the event when a drill of the consumer covers it. */
    void check(String consumer, ConsumedEvent event) {
        Drill drill = active.get(consumer);
        if (drill != null
                && (drill.organizationId() == null || drill.organizationId().equals(event.organizationId()))) {
            throw new IllegalStateException("Drill: " + consumer + " refuses event " + event.id() + " on purpose");
        }
    }
}
