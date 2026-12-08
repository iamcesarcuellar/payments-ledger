package com.iamcesarcuellar.ledger.api.events;

import com.iamcesarcuellar.ledger.common.events.EventCatalog;
import com.iamcesarcuellar.ledger.common.events.OutboxStore;
import com.iamcesarcuellar.ledger.common.events.OutboxStore.Pending;
import com.iamcesarcuellar.ledger.common.events.OutboxStore.Status;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.apache.kafka.clients.producer.Producer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.header.internals.RecordHeader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.SmartLifecycle;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The relay (ADR 70, 74): it publishes the outbox to Kafka by polling, and is the only piece that writes to Kafka.
 *
 * <p>Each round claims one lane with {@code FOR UPDATE SKIP LOCKED} and holds it, with its events, in a transaction that
 * lasts while it publishes (bounded by the producer's timeouts, by the wait for confirmations, by stopping at the first
 * event the producer refuses at once, and by {@code idle_in_transaction_session_timeout}); no
 * other relay publishes that lane meanwhile. The lane's oldest events go out in the order they were written, through an
 * idempotent producer acknowledged by every in-sync replica; an event is marked published only once Kafka confirmed it,
 * and only the events before the first one Kafka did not confirm are marked: the rest are sent again in a later round,
 * in order. A relay that dies between sending and marking sends them again too, and the consumers absorb the copies.
 *
 * <p>Kafka down never reaches the API's requests: the relay runs on threads of its own, the events wait in the outbox,
 * and the relay empties it when Kafka is back. The API's health does not include Kafka (ADR 75).
 *
 * <p>It takes its producers and declares its topics through what it is given (Kafka's producer and admin client in the
 * API), so that the tests run several relays over one outbox with a publisher of their own (ADR 131).
 */
class OutboxRelay implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxStore store;
    private final RelaySettings settings;
    private final Supplier<Producer<byte[], byte[]>> producers;
    private final Consumer<List<EventCatalog.Topic>> topics;
    private final TransactionTemplate transactions;
    private final TransactionTemplate apart;
    private final JdbcClient jdbc;
    private final ObjectProvider<Tracer> tracer;
    private final ObjectProvider<Propagator> propagator;
    private final MeterRegistry meters;
    private final Clock clock;
    private final AtomicReference<Producer<byte[], byte[]>> producer = new AtomicReference<>();
    private final AtomicLong pending = new AtomicLong();
    private final AtomicLong stoppedLanes = new AtomicLong();
    private final AtomicReference<Instant> oldestPending = new AtomicReference<>();
    private final AtomicReference<String> lastProblem = new AtomicReference<>();
    private final List<Thread> threads = new ArrayList<>();
    private volatile boolean running;
    private volatile CountDownLatch stopping = new CountDownLatch(1);
    private volatile boolean topicsReady;
    private volatile Instant lastMeasured = Instant.EPOCH;

    OutboxRelay(
            OutboxStore store,
            RelaySettings settings,
            Supplier<Producer<byte[], byte[]>> producers,
            Consumer<List<EventCatalog.Topic>> topics,
            PlatformTransactionManager transactionManager,
            JdbcClient jdbc,
            ObjectProvider<Tracer> tracer,
            ObjectProvider<Propagator> propagator,
            MeterRegistry meters,
            Clock clock) {
        this.store = store;
        this.settings = settings;
        this.producers = producers;
        this.topics = topics;
        this.transactions = new TransactionTemplate(transactionManager);
        this.apart = new TransactionTemplate(transactionManager);
        this.apart.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.jdbc = jdbc;
        this.tracer = tracer;
        this.propagator = propagator;
        this.meters = meters;
        this.clock = clock;
        Gauge.builder("ledger.events.outbox.pending", pending, AtomicLong::get)
                .description("Events in the outbox that wait to be published, as the relay last measured")
                .register(meters);
        Gauge.builder("ledger.events.outbox.oldest.age", this, OutboxRelay::oldestAgeSeconds)
                .description(
                        "How long the oldest event waiting in the outbox has waited; it keeps growing while Kafka is away")
                .baseUnit("seconds")
                .register(meters);
        Gauge.builder("ledger.events.outbox.lanes.stopped", stoppedLanes, AtomicLong::get)
                .description("Lanes of the outbox stopped because Kafka refused one of their events for good")
                .register(meters);
    }

    @Override
    public void start() {
        log.info(
                "The relay waits {} s for Kafka's confirmations of a round and gives the producer {} s to close; the "
                        + "producer gives up a send only after {} s (ADR 87)",
                settings.confirmLimit().toSeconds(),
                settings.closeLimit().toSeconds(),
                settings.deliveryTimeout().toSeconds());
        running = true;
        stopping = new CountDownLatch(1);
        for (int index = 0; index < settings.threads(); index++) {
            Thread thread = Thread.ofPlatform()
                    .name("outbox-relay-" + index)
                    .daemon(true)
                    .start(this::loop);
            threads.add(thread);
        }
    }

    /**
     * Lets the rounds under way end, which their wait for confirmations bounds: what Kafka confirms is marked published,
     * and no other relay sends it again (ADR 267). A round that does not end by then is interrupted.
     */
    @Override
    public void stop() {
        running = false;
        stopping.countDown();
        if (!join(settings.confirmLimit().plus(settings.closeLimit()))) {
            threads.forEach(Thread::interrupt);
            join(Duration.ofSeconds(5));
        }
        threads.clear();
        closeProducer();
    }

    /** Waits for the relay's threads to end, at most that long; whether they did. */
    private boolean join(Duration limit) {
        long deadline = System.nanoTime() + limit.toNanos();
        try {
            for (Thread thread : threads) {
                if (!thread.join(Duration.ofNanos(Math.max(1, deadline - System.nanoTime())))) {
                    return false;
                }
            }
            return true;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    private void loop() {
        int failures = 0;
        while (running) {
            try {
                measure();
                boolean published = round();
                failures = 0;
                recovered();
                if (!published) {
                    sleep(settings.pollInterval());
                }
            } catch (RuntimeException failed) {
                failures++;
                problem(failed);
                closeProducer();
                topicsReady = false;
                sleep(backoff(failures));
            }
        }
    }

    /** One lane, in one transaction: claim it, send its oldest events, wait for Kafka, mark the confirmed prefix. */
    private boolean round() {
        Producer<byte[], byte[]> kafka = producer();
        if (!topicsReady) {
            topics.accept(EventCatalog.TOPICS);
            topicsReady = true;
        }
        Outcome outcome = transactions.execute(status -> {
            jdbc.sql("SELECT set_config('idle_in_transaction_session_timeout', :limit, true)")
                    .param("limit", settings.holdLimit().toMillis() + "ms")
                    .query(String.class)
                    .single();
            Instant now = clock.instant();
            Optional<Integer> lane = store.claimLane(now);
            if (lane.isEmpty()) {
                return Outcome.NOTHING;
            }
            List<Pending> events = store.pending(lane.get(), settings.batchSize());
            if (events.isEmpty()) {
                return Outcome.NOTHING;
            }
            long sentBefore = store.lastSent(lane.get());
            long last = events.getLast().position();
            apart.executeWithoutResult(inner -> store.recordSent(lane.get(), last, now));
            return publish(kafka, lane.get(), events, sentBefore);
        });
        if (outcome == null || outcome == Outcome.NOTHING) {
            return false;
        }
        if (outcome == Outcome.INTERRUPTED) {
            throw new IllegalStateException("Kafka did not confirm every event of the round; the rest is sent again");
        }
        return true;
    }

    private enum Outcome {
        NOTHING,
        PUBLISHED,
        INTERRUPTED
    }

    /**
     * Sends the events in order, waits for each confirmation, and marks published the prefix Kafka confirmed. It stops
     * sending at the first event the producer refuses at once (no metadata within its blocking limit): the rest of the
     * lane waits for a later round, so a round never blocks once per event while Kafka is away. When the first event
     * that failed was refused for good (a record Kafka will never take), the lane stops with it (ADR 137).
     */
    private Outcome publish(Producer<byte[], byte[]> kafka, int lane, List<Pending> events, long sentBefore) {
        List<Future<RecordMetadata>> sent = new ArrayList<>(events.size());
        List<Span> spans = new ArrayList<>(events.size());
        // The round's wait is counted from its first send, the earliest instant any of its sends can time out from, so
        // that the producer is closed before it could give up any of them (ADR 87).
        long deadline = System.nanoTime() + settings.confirmLimit().toNanos();
        for (Pending event : events) {
            Span span = span(event);
            spans.add(span);
            Future<RecordMetadata> future = kafka.send(record(event, span));
            sent.add(future);
            if (refusedAtOnce(future)) {
                break;
            }
        }
        List<Long> confirmed = new ArrayList<>(events.size());
        RuntimeException missing = null;
        for (int index = 0; index < sent.size(); index++) {
            Pending event = events.get(index);
            Span span = spans.get(index);
            try {
                sent.get(index).get(Math.max(1, deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
                if (missing == null) {
                    confirmed.add(event.position());
                }
                if (span != null) {
                    span.end();
                }
            } catch (Exception failed) {
                if (missing == null) {
                    missing = new IllegalStateException(failed.getClass().getSimpleName() + ": " + failed.getMessage());
                    Throwable cause = failed instanceof ExecutionException wrapped && wrapped.getCause() != null
                            ? wrapped.getCause()
                            : failed;
                    if (refusedForGood(cause)
                            && store.stopLane(
                                    lane,
                                    event.eventId(),
                                    cause.getClass().getSimpleName() + ": " + cause.getMessage(),
                                    clock.instant())) {
                        log.error(
                                "Kafka refused event {} of lane {} for good ({}): the lane is stopped until the cause "
                                        + "is fixed and its stop cleared (ADR 137)",
                                event.eventId(),
                                lane,
                                cause.getClass().getSimpleName());
                    }
                }
                if (span != null) {
                    span.error(failed);
                    span.end();
                }
            }
        }
        Instant now = clock.instant();
        store.markPublished(confirmed, now);
        count(events.subList(0, confirmed.size()), sentBefore);
        return missing == null ? Outcome.PUBLISHED : Outcome.INTERRUPTED;
    }

    private ProducerRecord<byte[], byte[]> record(Pending event, Span span) {
        List<Header> headers = new ArrayList<>(6);
        headers.add(header("event-id", event.eventId().toString()));
        headers.add(header("event-type", event.eventType()));
        headers.add(header("event-schema-version", Integer.toString(event.schemaVersion())));
        headers.add(header("organization-id", event.organizationId().toString()));
        String traceparent = traceparent(span, event);
        if (traceparent != null) {
            headers.add(header("traceparent", traceparent));
        }
        return new ProducerRecord<>(
                event.topic(),
                null,
                event.occurredAt().toEpochMilli(),
                event.key().toString().getBytes(StandardCharsets.UTF_8),
                event.message().getBytes(StandardCharsets.UTF_8),
                headers);
    }

    /**
     * Whether Kafka refused this one record for good: it is too large, or not a valid record. Errors that may pass
     * (retriable ones, timeouts) and errors of the whole topic or connection (authorization, an unknown topic) leave the
     * lane to try again, since they hold back every later event too.
     */
    private static boolean refusedForGood(Throwable cause) {
        return cause instanceof org.apache.kafka.common.errors.RecordTooLargeException
                || cause instanceof org.apache.kafka.common.errors.RecordBatchTooLargeException
                || cause instanceof org.apache.kafka.common.InvalidRecordException
                || cause instanceof org.apache.kafka.common.errors.SerializationException;
    }

    /** Whether the producer failed the send before it left: its future is already done, with an error. */
    private static boolean refusedAtOnce(Future<RecordMetadata> future) {
        if (!future.isDone()) {
            return false;
        }
        try {
            future.get();
            return false;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return true;
        } catch (ExecutionException refused) {
            return true;
        }
    }

    /** The producer span's context when there is one, so the consumer's span hangs from it; the event's own otherwise. */
    private String traceparent(Span span, Pending event) {
        Propagator propagation = propagator.getIfAvailable();
        if (span == null || propagation == null) {
            return event.traceparent();
        }
        Map<String, String> carrier = new HashMap<>();
        propagation.inject(span.context(), carrier, (map, key, value) -> map.put(key, value));
        return carrier.getOrDefault("traceparent", event.traceparent());
    }

    /** A producer span that continues the trace of whoever wrote the event; none for events written without one. */
    private Span span(Pending event) {
        Tracer current = tracer.getIfAvailable();
        Propagator propagation = propagator.getIfAvailable();
        if (current == null || propagation == null || event.traceparent() == null) {
            return null;
        }
        return propagation
                .extract(Map.of("traceparent", event.traceparent()), (carrier, key) -> carrier.get(key))
                .name("publish " + event.topic())
                .kind(Span.Kind.PRODUCER)
                .tag("messaging.system", "kafka")
                .tag("messaging.destination.name", event.topic())
                .tag("messaging.message.id", event.eventId().toString())
                .start();
    }

    private void count(List<Pending> published, long sentBefore) {
        Map<String, long[]> byTopic = new HashMap<>();
        for (Pending event : published) {
            long[] counts = byTopic.computeIfAbsent(event.topic(), topic -> new long[2]);
            counts[0]++;
            if (event.position() <= sentBefore) {
                counts[1]++;
            }
        }
        byTopic.forEach((topic, counts) -> {
            Counter.builder("ledger.events.outbox.published")
                    .description("Events the relay published and Kafka confirmed, by topic")
                    .tag("topic", topic)
                    .register(meters)
                    .increment((double) counts[0]);
            if (counts[1] > 0) {
                Counter.builder("ledger.events.outbox.republished")
                        .description(
                                "Events published again because an earlier attempt was not confirmed or its relay died")
                        .tag("topic", topic)
                        .register(meters)
                        .increment((double) counts[1]);
            }
        });
    }

    /** What waits in the outbox, measured every few seconds by one of the relay's threads. */
    private void measure() {
        Instant now = clock.instant();
        if (Duration.between(lastMeasured, now).compareTo(settings.measureInterval()) < 0) {
            return;
        }
        lastMeasured = now;
        Status status = store.status();
        pending.set(status.pending());
        oldestPending.set(status.oldestPendingAt());
        stoppedLanes.set(store.stoppedLanes());
    }

    private double oldestAgeSeconds() {
        Instant oldest = oldestPending.get();
        return oldest == null
                ? 0
                : Math.max(0, Duration.between(oldest, clock.instant()).toMillis() / 1000.0);
    }

    private Producer<byte[], byte[]> producer() {
        Producer<byte[], byte[]> current = producer.get();
        if (current != null) {
            return current;
        }
        Producer<byte[], byte[]> created = producers.get();
        if (!producer.compareAndSet(null, created)) {
            created.close(Duration.ZERO);
            return producer.get();
        }
        return created;
    }

    private void closeProducer() {
        Producer<byte[], byte[]> current = producer.getAndSet(null);
        if (current != null) {
            try {
                current.close(settings.closeLimit());
            } catch (RuntimeException ignored) {
                // A producer that cannot even close is dropped: the next round makes a new one.
            }
        }
    }

    /** Logged once when the relay stops publishing, and once when it publishes again: never once per attempt. */
    private void problem(RuntimeException failed) {
        String message = failed.getClass().getSimpleName() + ": " + failed.getMessage();
        if (lastProblem.getAndSet(message) == null) {
            log.warn("The relay cannot publish the outbox now; the events wait there and it keeps trying: {}", message);
        }
    }

    private void recovered() {
        if (lastProblem.getAndSet(null) != null) {
            log.info("The relay publishes the outbox again");
        }
    }

    private Duration backoff(int failures) {
        long seconds = Math.min(settings.maxBackoff().toSeconds(), 1L << Math.min(failures, 5));
        return Duration.ofSeconds(seconds);
    }

    /** Waits that long, or until the relay is told to stop. */
    private void sleep(Duration duration) {
        try {
            stopping.await(duration.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static Header header(String name, String value) {
        return new RecordHeader(name, value.getBytes(StandardCharsets.UTF_8));
    }
}
