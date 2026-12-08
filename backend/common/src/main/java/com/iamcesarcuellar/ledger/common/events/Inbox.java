package com.iamcesarcuellar.ledger.common.events;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Which events each consumer has applied (ADR 76). A consumer marks an event here in the same transaction as its effect:
 * the first time, the mark is written and the effect follows; an event that arrives again (Kafka delivers at least once)
 * finds its mark and has no effect. The events of one read are marked together (ADR 260). Two copies applied at once by
 * two consumers of the same group meet on the primary key: the second waits for the first's transaction and then finds
 * the mark, or applies the event if the first rolled back.
 */
public class Inbox {

    private final JdbcClient jdbc;
    private final Clock clock;

    public Inbox(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** Marks the event as applied by the consumer, in the caller's transaction; false when it was applied already. */
    public boolean firstTime(String consumer, UUID eventId, String eventType) {
        requireTransaction();
        return jdbc.sql("""
                        INSERT INTO common.inbox (consumer, event_id, event_type, processed_at)
                        VALUES (:consumer, :eventId, :eventType, :now)
                        ON CONFLICT (consumer, event_id) DO NOTHING""")
                        .param("consumer", consumer)
                        .param("eventId", eventId)
                        .param("eventType", eventType)
                        .param("now", OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC))
                        .update()
                == 1;
    }

    /**
     * Marks several events as applied by the consumer, by their identifiers with their types, in one statement of the
     * caller's transaction; answers the ones applied for the first time, and leaves out the ones applied already.
     */
    public Set<UUID> firstTimes(String consumer, Map<UUID, String> eventTypes) {
        requireTransaction();
        if (eventTypes.isEmpty()) {
            return Set.of();
        }
        return Set.copyOf(jdbc.sql("""
                        INSERT INTO common.inbox (consumer, event_id, event_type, processed_at)
                        SELECT :consumer, event_id, event_type, :now
                        FROM unnest(:ids::uuid[], :types::text[]) AS event (event_id, event_type)
                        ON CONFLICT (consumer, event_id) DO NOTHING
                        RETURNING event_id""")
                .param("consumer", consumer)
                .param("ids", eventTypes.keySet().toArray(UUID[]::new))
                .param("types", eventTypes.values().toArray(String[]::new))
                .param("now", OffsetDateTime.ofInstant(clock.instant(), ZoneOffset.UTC))
                .query((row, number) -> row.getObject("event_id", UUID.class))
                .list());
    }

    /** Forgets every event the consumer applied, in the caller's transaction: a projection rebuilt from the start. */
    public int forget(String consumer) {
        requireTransaction();
        return jdbc.sql("DELETE FROM common.inbox WHERE consumer = :consumer")
                .param("consumer", consumer)
                .update();
    }

    private static void requireTransaction() {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("The inbox is written in the transaction of the event's effect");
        }
    }
}
