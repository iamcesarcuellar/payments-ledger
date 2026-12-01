package com.iamcesarcuellar.ledger.testing;

import com.iamcesarcuellar.ledger.common.events.OutboxStore;
import com.iamcesarcuellar.ledger.worker.events.TestConsumers;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The tests' publisher (ADR 130): what the relay publishes to Kafka and the worker's consumers read from it, done in one
 * step. Every event the outbox holds unpublished, oldest first, is handed to each consumer of its topic with the worker's
 * own processor and then marked published, as the relay marks what Kafka confirmed. A consumer that cannot apply an
 * event fails the test: in the product it would retry and end in the failed topic. Each event is first checked against
 * the JSON Schema of its type and version (EventSchemas).
 */
public final class TestEvents {

    private record Pending(long position, UUID eventId, String topic, String key, String message) {}

    private static TestConsumers consumers;

    private TestEvents() {}

    /** Publishes everything the outbox holds, until it holds nothing unpublished; answers how many events went out. */
    public static synchronized int publish() {
        if (consumers == null) {
            consumers = new TestConsumers(TestApplication.context());
        }
        JdbcClient jdbc = TestApplication.jdbc();
        OutboxStore store = TestApplication.bean(OutboxStore.class);
        int published = 0;
        while (true) {
            List<Pending> pending = jdbc.sql("""
                            SELECT position, event_id, topic, event_key::text AS event_key, message FROM common.outbox
                            WHERE published_at IS NULL ORDER BY position LIMIT 500""")
                    .query((row, number) -> new Pending(
                            row.getLong("position"),
                            row.getObject("event_id", UUID.class),
                            row.getString("topic"),
                            row.getString("event_key"),
                            row.getString("message")))
                    .list();
            if (pending.isEmpty()) {
                return published;
            }
            List<Long> positions = new ArrayList<>();
            for (Pending event : pending) {
                // Every event the product writes follows the schema of its type in the repository (ADR 142).
                EventSchemas.require(event.message());
                deliver(event.topic(), event.key(), event.message());
                positions.add(event.position());
            }
            store.markPublished(positions, TestApplication.CLOCK.instant());
            published += pending.size();
        }
    }

    /** Hands one event to its consumers again, as Kafka does when it delivers a record twice. */
    public static synchronized List<TestConsumers.Outcome> deliverAgain(UUID eventId) {
        if (consumers == null) {
            consumers = new TestConsumers(TestApplication.context());
        }
        Pending event = TestApplication.jdbc()
                .sql("""
                        SELECT position, event_id, topic, event_key::text AS event_key, message FROM common.outbox
                        WHERE event_id = :eventId""")
                .param("eventId", eventId)
                .query((row, number) -> new Pending(
                        row.getLong("position"),
                        row.getObject("event_id", UUID.class),
                        row.getString("topic"),
                        row.getString("event_key"),
                        row.getString("message")))
                .single();
        return consumers.deliver(event.topic(), event.key(), event.message());
    }

    /** Hands a record, as a publisher delivered it, to the consumers of its topic (copies included). */
    public static synchronized void deliverRecord(String topic, String key, String message) {
        if (consumers == null) {
            consumers = new TestConsumers(TestApplication.context());
        }
        deliver(topic, key, message);
    }

    private static void deliver(String topic, String key, String message) {
        for (TestConsumers.Outcome outcome : consumers.deliver(topic, key, message)) {
            if (outcome.outcome().equals("FAILED")) {
                throw new AssertionError(
                        "The consumer " + outcome.consumer() + " could not apply an event of " + topic + ": " + message,
                        outcome.failure());
            }
        }
    }
}
