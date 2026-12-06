package com.iamcesarcuellar.ledger.api.events;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.common.events.OutboxStore;
import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Await;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestEvents;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.kafka.clients.producer.Callback;
import org.apache.kafka.clients.producer.MockProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.RecordTooLargeException;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * An event that Kafka refuses for good, followed by more events of its lane (ADR 137): the relay stops the lane, says
 * which event stopped it and why, publishes nothing more of it and sends nothing of it again, while the other lanes go
 * on. The refusal comes at once (the producer refuses the record before it leaves) or later (the broker refuses it after
 * later records of the lane were sent).
 */
@Tag("edge-cases")
class RelayLaneStopTest {

    /** Refuses one event for good, at once or a moment later, and confirms every other; counts the sends of each. */
    static final class RefusingPublisher extends MockProducer<byte[], byte[]> {

        private final UUID refused;
        private final boolean atOnce;
        private final Map<UUID, AtomicInteger> sends;
        private final ScheduledExecutorService later;

        RefusingPublisher(
                UUID refused, boolean atOnce, Map<UUID, AtomicInteger> sends, ScheduledExecutorService later) {
            super(true, null, new ByteArraySerializer(), new ByteArraySerializer());
            this.refused = refused;
            this.atOnce = atOnce;
            this.sends = sends;
            this.later = later;
        }

        @Override
        public synchronized Future<RecordMetadata> send(ProducerRecord<byte[], byte[]> record, Callback callback) {
            UUID event = UUID.fromString(
                    new String(record.headers().lastHeader("event-id").value(), StandardCharsets.UTF_8));
            sends.computeIfAbsent(event, id -> new AtomicInteger()).incrementAndGet();
            if (event.equals(refused)) {
                RecordTooLargeException tooLarge = new RecordTooLargeException("The tests' publisher never takes it");
                if (atOnce) {
                    return CompletableFuture.failedFuture(tooLarge);
                }
                CompletableFuture<RecordMetadata> answer = new CompletableFuture<>();
                // The answer is what the relay waits for; the scheduling's own future is not.
                var _ = later.schedule(() -> answer.completeExceptionally(tooLarge), 20, TimeUnit.MILLISECONDS);
                return answer;
            }
            return CompletableFuture.completedFuture(new RecordMetadata(
                    new TopicPartition(record.topic(), 0),
                    0,
                    0,
                    System.currentTimeMillis(),
                    record.key().length,
                    record.value().length));
        }
    }

    @ParameterizedTest(name = "refused {0}")
    @ValueSource(strings = {"at once", "later"})
    void anEventRefusedForGoodStopsItsLaneAndTheOtherLanesGoOn(String when) throws Exception {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        TestOrg.Wallet other = organization.wallet("customer");
        UUID bank = organization.account("payout_bank");
        TestEvents.publish();
        JdbcClient jdbc = TestApplication.jdbc();
        for (int index = 0; index < 4; index++) {
            api.post(
                            "/api/v1/entries",
                            TestOrg.entryBody("Toward a refused event", bank, wallet.accountId(), 100 + index),
                            Keys.fresh())
                    .expect(201);
        }
        List<Map<String, Object>> lane = jdbc.sql("""
                        SELECT event_id, position, lane FROM common.outbox
                        WHERE organization_id = :org AND event_key = :key AND published_at IS NULL ORDER BY position""")
                .param("org", organization.id)
                .param("key", wallet.accountId())
                .query()
                .listOfRows();
        assertThat(lane)
                .as("the wallet's movements, one per entry, all in one lane")
                .hasSize(4);
        UUID refused = (UUID) lane.get(1).get("event_id");
        int number = ((Number) lane.get(1).get("lane")).intValue();
        Map<UUID, AtomicInteger> sends = new ConcurrentHashMap<>();
        ScheduledExecutorService later = Executors.newScheduledThreadPool(1);
        RelaySettings settings = new RelaySettings(
                "unused:9092",
                1,
                25,
                Duration.ofMillis(20),
                Duration.ofSeconds(5),
                Duration.ofSeconds(1),
                Duration.ofSeconds(60),
                Duration.ofSeconds(1),
                Duration.ofSeconds(5),
                (short) 1,
                1,
                null);
        OutboxRelay relay = new OutboxRelay(
                TestApplication.bean(OutboxStore.class),
                settings,
                () -> new RefusingPublisher(refused, "at once".equals(when), sends, later),
                topics -> {},
                TestApplication.bean(PlatformTransactionManager.class),
                jdbc,
                TestApplication.context().getBeanProvider(Tracer.class),
                TestApplication.context().getBeanProvider(Propagator.class),
                new SimpleMeterRegistry(),
                Clock.systemUTC());
        relay.start();
        try {
            Await.until(
                    "the lane stopped",
                    Duration.ofSeconds(30),
                    () -> jdbc.sql("""
                            SELECT stopped_at IS NOT NULL FROM common.outbox_lanes WHERE lane = :lane""")
                            .param("lane", number)
                            .query(Boolean.class)
                            .single());
            Map<String, Object> stop =
                    jdbc.sql("""
                            SELECT stopped_by_event, stopped_reason FROM common.outbox_lanes WHERE lane = :lane""").param("lane", number).query().singleRow();
            assertThat(stop.get("stopped_by_event")).isEqualTo(refused);
            assertThat((String) stop.get("stopped_reason")).startsWith("RecordTooLargeException");
            Map<UUID, Integer> sentWhenStopped = snapshot(sends);
            // Events of another lane go on while this one stays stopped.
            UUID elsewhere = laneOtherThan(api, organization, other, bank, number);
            Await.until(
                    "an event of another lane published",
                    Duration.ofSeconds(30),
                    () -> jdbc.sql("""
                            SELECT published_at IS NOT NULL FROM common.outbox WHERE event_id = :event""")
                            .param("event", elsewhere)
                            .query(Boolean.class)
                            .single());
            assertThat(published(jdbc, lane.get(0)))
                    .as("the event before the refused one")
                    .isTrue();
            for (Map<String, Object> event : lane.subList(1, 4)) {
                assertThat(published(jdbc, event))
                        .as("the refused event and those after it")
                        .isFalse();
                UUID id = (UUID) event.get("event_id");
                assertThat(sends.getOrDefault(id, new AtomicInteger()).get())
                        .as("not sent again once the lane stopped")
                        .isEqualTo(sentWhenStopped.getOrDefault(id, 0));
            }
        } finally {
            relay.stop();
            later.shutdown();
            later.awaitTermination(1, TimeUnit.MINUTES);
            jdbc.sql("""
                            UPDATE common.outbox_lanes SET stopped_at = NULL, stopped_by_event = NULL, stopped_reason = NULL
                            WHERE lane = :lane""").param("lane", number).update();
            TestEvents.publish();
        }
    }

    /** Records entries on another wallet until one of its events falls in another lane, and answers that event. */
    private static UUID laneOtherThan(Api api, TestOrg organization, TestOrg.Wallet other, UUID bank, int stopped) {
        JdbcClient jdbc = TestApplication.jdbc();
        TestOrg.Wallet wallet = other;
        for (int attempt = 0; attempt < 32; attempt++) {
            api.post(
                            "/api/v1/entries",
                            TestOrg.entryBody("In another lane", bank, wallet.accountId(), 50 + attempt),
                            Keys.fresh())
                    .expect(201);
            List<UUID> found = jdbc.sql("""
                            SELECT event_id FROM common.outbox WHERE organization_id = :org AND event_key = :key
                            AND lane <> :lane ORDER BY position DESC LIMIT 1""")
                    .param("org", organization.id)
                    .param("key", wallet.accountId())
                    .param("lane", stopped)
                    .query(UUID.class)
                    .list();
            if (!found.isEmpty()) {
                return found.getFirst();
            }
            wallet = organization.wallet("customer");
        }
        throw new AssertionError("no wallet's events fell in another lane");
    }

    private static boolean published(JdbcClient jdbc, Map<String, Object> event) {
        return jdbc.sql("SELECT published_at IS NOT NULL FROM common.outbox WHERE event_id = :event")
                .param("event", event.get("event_id"))
                .query(Boolean.class)
                .single();
    }

    private static Map<UUID, Integer> snapshot(Map<UUID, AtomicInteger> sends) {
        Map<UUID, Integer> copy = new ConcurrentHashMap<>();
        sends.forEach((event, count) -> copy.put(event, count.get()));
        return copy;
    }
}
