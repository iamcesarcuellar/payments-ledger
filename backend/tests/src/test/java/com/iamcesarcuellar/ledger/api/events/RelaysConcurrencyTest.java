package com.iamcesarcuellar.ledger.api.events;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.common.events.OutboxStore;
import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Await;
import com.iamcesarcuellar.ledger.testing.Concurrency;
import com.iamcesarcuellar.ledger.testing.Invariants;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestEvents;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import com.iamcesarcuellar.ledger.testing.TestRun;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.producer.Callback;
import org.apache.kafka.clients.producer.MockProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.TimeoutException;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * Several relays over the same lanes of the outbox (ADR 70, 74, 87), with a publisher of the tests in place of Kafka
 * that confirms most sends at once, confirms others a moment later and refuses a few: while entries keep arriving, every
 * event of the organization is delivered at least once; within its lane, events are first delivered in the order they
 * were written; and no event is marked published that was not delivered. The copies are then handed to the consumers,
 * whose inbox absorbs them, and every invariant holds.
 */
@Tag("concurrency")
class RelaysConcurrencyTest {

    /** A send the publisher confirmed: the event, its lane's key and where in the outbox it was. */
    record Delivered(UUID eventId, String topic, String key, String message) {}

    /** Kafka's place in the tests: it keeps what it confirms, in the order it confirms it. */
    static final class TestPublisher extends MockProducer<byte[], byte[]> {

        private final List<Delivered> delivered;
        private final SplittableRandom random;
        private final ScheduledExecutorService later;

        TestPublisher(List<Delivered> delivered, long seed, ScheduledExecutorService later) {
            super(true, null, new ByteArraySerializer(), new ByteArraySerializer());
            this.delivered = delivered;
            this.random = new SplittableRandom(seed);
            this.later = later;
        }

        @Override
        public synchronized Future<RecordMetadata> send(ProducerRecord<byte[], byte[]> record, Callback callback) {
            int fate = random.nextInt(100);
            if (fate < 2) {
                return CompletableFuture.failedFuture(new TimeoutException("The tests' publisher refused this send"));
            }
            Delivered event = new Delivered(
                    UUID.fromString(
                            new String(record.headers().lastHeader("event-id").value(), StandardCharsets.UTF_8)),
                    record.topic(),
                    new String(record.key(), StandardCharsets.UTF_8),
                    new String(record.value(), StandardCharsets.UTF_8));
            RecordMetadata metadata = new RecordMetadata(
                    new TopicPartition(record.topic(), 0),
                    0,
                    0,
                    System.currentTimeMillis(),
                    record.key().length,
                    record.value().length);
            // Kafka appends a record in the order it was sent; its confirmation may come a moment later.
            synchronized (delivered) {
                delivered.add(event);
            }
            if (fate < 12) {
                CompletableFuture<RecordMetadata> confirmed = new CompletableFuture<>();
                // The confirmation is what the relay waits for; the scheduling's own future is not.
                var _ = later.schedule(
                        () -> confirmed.complete(metadata), 1 + random.nextInt(20), TimeUnit.MILLISECONDS);
                return confirmed;
            }
            return CompletableFuture.completedFuture(metadata);
        }
    }

    @Test
    void relaysOverTheSameLanesDeliverEveryEventInItsLanesOrderAndMarkOnlyWhatWasDelivered() throws Exception {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        UUID bank = organization.account("payout_bank");
        TestEvents.publish();
        JdbcClient jdbc = TestApplication.jdbc();
        int relays = TestRun.scaled(3, 6);
        for (int round = 1; round <= Concurrency.rounds(); round++) {
            TestEvents.publish();
            long start = jdbc.sql("SELECT coalesce(max(position), 0) FROM common.outbox")
                    .query(Long.class)
                    .single();
            List<Delivered> delivered = new ArrayList<>();
            ScheduledExecutorService later = Executors.newScheduledThreadPool(2);
            RelaySettings settings = new RelaySettings(
                    "unused:9092",
                    2,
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
            List<OutboxRelay> running = new ArrayList<>();
            for (int index = 0; index < relays; index++) {
                long seed = TestRun.seed() + round * 100L + index;
                running.add(new OutboxRelay(
                        TestApplication.bean(OutboxStore.class),
                        settings,
                        () -> new TestPublisher(delivered, seed, later),
                        topics -> {},
                        TestApplication.bean(PlatformTransactionManager.class),
                        jdbc,
                        TestApplication.context().getBeanProvider(Tracer.class),
                        TestApplication.context().getBeanProvider(Propagator.class),
                        new SimpleMeterRegistry(),
                        Clock.systemUTC()));
            }
            running.forEach(OutboxRelay::start);
            try {
                Concurrency.round(
                        "relays over the same lanes, while entries arrive",
                        8,
                        TestRun.scaled(200, 1000),
                        number -> Concurrency.noServerError(
                                        api.post(
                                                "/api/v1/entries",
                                                TestOrg.entryBody("Relayed", bank, wallet.accountId(), 10 + number),
                                                Keys.fresh()),
                                        "an entry")
                                .expect(201));
                Await.until(
                        "every event of the organization published",
                        Duration.ofMinutes(3),
                        () -> jdbc.sql("""
                                SELECT count(*) FROM common.outbox WHERE organization_id = :org AND published_at IS NULL""")
                                        .param("org", organization.id)
                                        .query(Long.class)
                                        .single()
                                == 0);
            } finally {
                running.forEach(OutboxRelay::stop);
                later.shutdown();
                later.awaitTermination(1, TimeUnit.MINUTES);
            }
            List<Map<String, Object>> outbox = jdbc.sql("""
                            SELECT event_id, lane, position, published_at IS NOT NULL AS published FROM common.outbox
                            WHERE organization_id = :org AND position > :start ORDER BY position""")
                    .param("org", organization.id)
                    .param("start", start)
                    .query()
                    .listOfRows();
            assertThat(outbox).as("events written while the relays ran").isNotEmpty();
            Set<UUID> confirmed = new HashSet<>();
            delivered.forEach(event -> confirmed.add(event.eventId()));
            Map<UUID, long[]> place = new HashMap<>();
            for (Map<String, Object> row : outbox) {
                UUID event = (UUID) row.get("event_id");
                place.put(event, new long[] {
                    ((Number) row.get("lane")).longValue(), ((Number) row.get("position")).longValue()
                });
                assertThat(confirmed)
                        .as("event " + event + " was delivered at least once")
                        .contains(event);
                assertThat((Boolean) row.get("published"))
                        .as("event " + event + " is marked published")
                        .isTrue();
            }
            Map<Long, Long> lastFirstDelivery = new HashMap<>();
            Set<UUID> seen = new HashSet<>();
            for (Delivered event : delivered) {
                long[] where = place.get(event.eventId());
                if (where == null || !seen.add(event.eventId())) {
                    continue;
                }
                long previous = lastFirstDelivery.getOrDefault(where[0], -1L);
                assertThat(where[1])
                        .as("in lane " + where[0] + ", events are first delivered in the order they were written")
                        .isGreaterThan(previous);
                lastFirstDelivery.put(where[0], where[1]);
            }
            for (Delivered event : delivered) {
                TestEvents.deliverRecord(event.topic(), event.key(), event.message());
            }
            Invariants.hold(organization.id);
        }
    }
}
