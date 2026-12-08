package com.iamcesarcuellar.ledger.worker.events;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.common.events.ConsumedEvent;
import com.iamcesarcuellar.ledger.common.events.EventCatalog;
import com.iamcesarcuellar.ledger.common.events.Inbox;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.json.JsonMapper;

/**
 * The records of one read of a partition, applied together in one transaction (ADR 260): each event has its effect once,
 * in the order of the records, however many times it is among them or was applied before; and when one of them cannot be
 * applied, none of them is, so that the consumer applies them one by one and only that one fails.
 */
@Tag("edge-cases")
class EventsTogetherTest {

    private static final String CONSUMER = "read-together";
    private static final String TOPIC = EventCatalog.MOVEMENTS.name();
    private static final String TAKEN = EventCatalog.MOVEMENT_RECORDED.name();
    private static final String UNTAKEN = "payment.completed";

    private final List<UUID> effects = new ArrayList<>();
    private final Drills drills = new Drills(true);
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final EventProcessor processor = new EventProcessor(
            TestApplication.context().getBean(Inbox.class),
            TestApplication.context().getBean(PlatformTransactionManager.class),
            TestApplication.context().getBean(JsonMapper.class),
            drills,
            TestApplication.context().getBeanProvider(Tracer.class),
            TestApplication.context().getBeanProvider(Propagator.class),
            meters);
    private UUID refused;
    private final ConsumerDefinition consumer = new ConsumerDefinition(
            CONSUMER,
            List.of(TOPIC),
            new ConsumerDefinition.Handler() {
                @Override
                public boolean takes(String type) {
                    return TAKEN.equals(type);
                }

                @Override
                public void apply(ConsumedEvent event) {
                    if (event.id().equals(refused)) {
                        throw new IllegalStateException("An effect that cannot be written");
                    }
                    effects.add(event.id());
                }
            },
            null);

    @AfterEach
    void forget() {
        TestApplication.jdbc()
                .sql("DELETE FROM common.inbox WHERE consumer = :consumer")
                .param("consumer", CONSUMER)
                .update();
    }

    @Test
    void eachEventOfAReadHasItsEffectOnceInTheOrderOfTheRead() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        UUID third = UUID.randomUUID();

        assertThat(together(message(first), message(second), message(first), message(UUID.randomUUID(), UNTAKEN)))
                .as("a copy of the first among them, and one of a type the consumer does not take")
                .containsExactly("APPLIED", "APPLIED", "DUPLICATE", "IGNORED");
        assertThat(together(message(second), message(third)))
                .as("one the consumer applied before")
                .containsExactly("DUPLICATE", "APPLIED");

        assertThat(effects).containsExactly(first, second, third);
        assertThat(marked()).containsExactlyInAnyOrder(first, second, third);
        assertThat(meters.get("ledger.events.consumed")
                        .tags("consumer", CONSUMER, "topic", TOPIC, "outcome", "applied")
                        .counter()
                        .count())
                .isEqualTo(3.0);
    }

    @Test
    void whenOneCannotBeAppliedNoneIsAndTheConsumerAppliesThemOneByOne() {
        UUID before = UUID.randomUUID();
        UUID bad = UUID.randomUUID();
        UUID after = UUID.randomUUID();
        refused = bad;
        List<ConsumerRecord<byte[], byte[]>> read = read(message(before), message(bad), message(after));

        assertThat(processor.together(consumer, read))
                .as("one whose effect fails")
                .isEmpty();
        assertThat(processor.together(consumer, read(message(before), "not an event")))
                .as("one that cannot be read")
                .isEmpty();
        drills.on(CONSUMER, null);
        assertThat(processor.together(consumer, read(message(before))))
                .as("one a drill refuses")
                .isEmpty();
        drills.off(CONSUMER);
        assertThat(marked())
                .as("nothing of a read that cannot be applied together")
                .isEmpty();

        effects.clear();
        assertThat(read.stream()
                        .map(record ->
                                processor.process(consumer, record).outcome().name()))
                .containsExactly("APPLIED", "FAILED", "APPLIED");
        assertThat(effects).containsExactly(before, after);
        assertThat(marked()).containsExactlyInAnyOrder(before, after);
    }

    private List<String> together(String... messages) {
        Optional<List<EventProcessor.Result>> results = processor.together(consumer, read(messages));
        assertThat(results).as("applied together").isPresent();
        return results.orElseThrow().stream()
                .map(result -> result.outcome().name())
                .toList();
    }

    private static List<UUID> marked() {
        return TestApplication.jdbc()
                .sql("SELECT event_id FROM common.inbox WHERE consumer = :consumer")
                .param("consumer", CONSUMER)
                .query(UUID.class)
                .list();
    }

    private static List<ConsumerRecord<byte[], byte[]>> read(String... messages) {
        List<ConsumerRecord<byte[], byte[]>> records = new ArrayList<>();
        for (int offset = 0; offset < messages.length; offset++) {
            records.add(new ConsumerRecord<>(
                    TOPIC, 0, offset, new byte[0], messages[offset].getBytes(StandardCharsets.UTF_8)));
        }
        return records;
    }

    private static String message(UUID event) {
        return message(event, TAKEN);
    }

    private static String message(UUID event, String type) {
        return """
                {"id":"%s","type":"%s","schemaVersion":1,"occurredAt":"%s","organizationId":"%s","key":"%s","data":{}}\
                """.formatted(event, type, Instant.now(), UUID.randomUUID(), UUID.randomUUID());
    }
}
