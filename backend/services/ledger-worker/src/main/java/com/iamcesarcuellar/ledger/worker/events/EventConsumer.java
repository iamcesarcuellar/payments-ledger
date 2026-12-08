package com.iamcesarcuellar.ledger.worker.events;

import com.iamcesarcuellar.ledger.worker.events.EventProcessor.Outcome;
import com.iamcesarcuellar.ledger.worker.events.EventProcessor.Result;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.kafka.clients.consumer.ConsumerRebalanceListener;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.InterruptException;
import org.apache.kafka.common.errors.WakeupException;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.header.Headers;
import org.apache.kafka.common.header.internals.RecordHeader;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * One consumer group's loop in this worker (ADR 76, 77): it reads its topics of facts and its retry topics, applies their
 * records through the processor, and commits the offsets by hand once the effects have committed. A record of a retry
 * topic waits until it is due: its partition is paused, the consumer goes back to it, and resumes when its time comes.
 * What cannot be applied goes on to the next retry topic, or to the failed topic after the last, with the reason.
 *
 * <p>A rebuilt consumer (the movements projection) also rebuilds here, on its own thread: it commits the start of its
 * topic first, then deletes the projection and forgets its inbox in one transaction, then reads the topic again; it is
 * done when it reaches the end offsets the topic had when it went back (ADR 78).
 */
class EventConsumer implements Runnable {

    private static final Logger log = LoggerFactory.getLogger(EventConsumer.class);
    private static final Set<String> FORWARD_HEADERS =
            Set.of("retry-step", "retry-due-at", "failure-reason", "failed-at", "failed-by");
    /** How long a consumer that was told to stop waits for Kafka to take its last commit. */
    private static final Duration LAST_COMMIT = Duration.ofSeconds(5);

    private final ConsumerDefinition definition;
    private final ConsumerSettings settings;
    private final EventProcessor processor;
    private final AtomicReference<KafkaProducer<byte[], byte[]>> forwarder;
    private final JsonMapper mapper;
    private final Clock clock;
    private final AtomicBoolean rebuildRequested = new AtomicBoolean();
    private final Map<TopicPartition, Long> pausedUntil = new HashMap<>();
    private final AtomicReference<String> lastProblem = new AtomicReference<>();
    private volatile boolean running = true;
    private volatile KafkaConsumer<byte[], byte[]> current;
    private Map<TopicPartition, Long> rebuildTargets;

    EventConsumer(
            ConsumerDefinition definition,
            ConsumerSettings settings,
            EventProcessor processor,
            AtomicReference<KafkaProducer<byte[], byte[]>> forwarder,
            JsonMapper mapper,
            Clock clock) {
        this.definition = definition;
        this.settings = settings;
        this.processor = processor;
        this.forwarder = forwarder;
        this.mapper = mapper;
        this.clock = clock;
    }

    void requestRebuild() {
        if (definition.rebuild() == null) {
            throw new IllegalStateException(definition.name() + " is not rebuilt");
        }
        rebuildRequested.set(true);
    }

    boolean rebuildPending() {
        return rebuildRequested.get();
    }

    void stop() {
        running = false;
        KafkaConsumer<byte[], byte[]> consumer = current;
        if (consumer != null) {
            consumer.wakeup();
        }
    }

    @Override
    public void run() {
        int failures = 0;
        while (running) {
            try (KafkaConsumer<byte[], byte[]> consumer = new KafkaConsumer<>(
                    settings.consumer(definition.groupId(), "ledger-worker-" + definition.name()))) {
                current = consumer;
                List<String> topics = new ArrayList<>(definition.sourceTopics());
                topics.addAll(definition.retryTopics(settings.retryDelays().size()));
                consumer.subscribe(topics, new Rebalance());
                resumeRebuild();
                while (running) {
                    rebuild(consumer);
                    resumeDue(consumer);
                    ConsumerRecords<byte[], byte[]> records = consumer.poll(settings.pollTimeout());
                    for (TopicPartition partition : records.partitions()) {
                        process(consumer, partition, records.records(partition));
                    }
                    finishRebuild(consumer);
                    failures = 0;
                    recovered();
                }
            } catch (WakeupException | InterruptException stopping) {
                if (running) {
                    problem(stopping);
                }
            } catch (RuntimeException failed) {
                failures++;
                problem(failed);
                pause(Duration.ofSeconds(Math.min(30, 1L << Math.min(failures, 5))));
            } finally {
                current = null;
                pausedUntil.clear();
            }
        }
    }

    /**
     * The records of one partition, in order: the ones of a topic of facts together when they can be (ADR 260), one by one
     * otherwise. A retry record not due yet pauses the partition at it; a record that could not be forwarded (Kafka away)
     * stops the partition at it, to be read again in a moment. The offsets of what was done are committed then.
     */
    private void process(
            KafkaConsumer<byte[], byte[]> consumer,
            TopicPartition partition,
            List<ConsumerRecord<byte[], byte[]>> records) {
        int stage = definition.stageOf(partition.topic(), settings.retryDelays().size());
        if (stage == 0 && records.size() > 1) {
            Optional<List<Result>> together = processor.together(definition, records);
            if (together.isPresent()) {
                if (rebuildTargets == null) {
                    Instant now = clock.instant();
                    for (Result result : together.get()) {
                        if (result.outcome() == Outcome.APPLIED) {
                            processor.delivered(definition, result.occurredAt(), now);
                        }
                    }
                }
                commit(consumer, partition, records.getLast().offset() + 1);
                return;
            }
        }
        long next = -1;
        for (ConsumerRecord<byte[], byte[]> record : records) {
            if (stage > 0) {
                long due = dueAt(record);
                if (due > clock.millis()) {
                    hold(consumer, partition, record.offset(), due);
                    break;
                }
            }
            Result result = processor.process(definition, record);
            if (result.outcome() == Outcome.APPLIED && rebuildTargets == null) {
                processor.delivered(definition, result.occurredAt(), clock.instant());
            }
            if (result.outcome() == Outcome.FAILED) {
                try {
                    forward(record, stage, result.failure());
                } catch (RuntimeException unreachable) {
                    problem(unreachable);
                    hold(consumer, partition, record.offset(), clock.millis() + 5_000);
                    break;
                }
            }
            next = record.offset() + 1;
        }
        if (next >= 0) {
            commit(consumer, partition, next);
        }
    }

    /**
     * Commits that the partition was read up to that offset. A stop that wakes the consumer up meanwhile lets it commit
     * first, within a moment: what was applied is not read again by the next instance (ADR 267).
     */
    private static void commit(KafkaConsumer<byte[], byte[]> consumer, TopicPartition partition, long next) {
        Map<TopicPartition, OffsetAndMetadata> done = Map.of(partition, new OffsetAndMetadata(next));
        try {
            consumer.commitSync(done);
        } catch (WakeupException stopping) {
            consumer.commitSync(done, LAST_COMMIT);
            throw stopping;
        }
    }

    /** Sends the record on to the next retry topic, or to the failed topic after the last, and waits for Kafka. */
    void forward(ConsumerRecord<byte[], byte[]> record, int stage, RuntimeException failure) {
        int steps = settings.retryDelays().size();
        int nextStage = stage + 1;
        boolean retried = nextStage <= steps;
        String target = retried ? definition.retryTopic(nextStage) : definition.failedTopic();
        long now = clock.millis();
        Headers headers = new RecordHeaders();
        for (Header header : record.headers()) {
            if (!FORWARD_HEADERS.contains(header.key())) {
                headers.add(header);
            }
        }
        if (stage == 0) {
            headers.add(text("original-topic", record.topic()));
            headers.add(text("original-partition", Integer.toString(record.partition())));
            headers.add(text("original-offset", Long.toString(record.offset())));
        }
        headers.add(text("retry-step", Integer.toString(Math.min(nextStage, steps + 1))));
        headers.add(text(
                "retry-due-at",
                Long.toString(
                        retried
                                ? now
                                        + settings.retryDelays()
                                                .get(nextStage - 1)
                                                .toMillis()
                                : now)));
        headers.add(text("failure-reason", EventProcessor.describe(failure)));
        headers.add(text("failed-at", Long.toString(now)));
        headers.add(text("failed-by", definition.name()));
        KafkaProducer<byte[], byte[]> producer = forwarder.get();
        if (producer == null) {
            throw new IllegalStateException("The forwarder is not ready");
        }
        try {
            producer.send(new ProducerRecord<>(target, null, record.key(), record.value(), headers))
                    .get(15, TimeUnit.SECONDS);
        } catch (Exception failed) {
            throw new IllegalStateException("Could not forward to " + target + ": " + failed.getMessage(), failed);
        }
        processor.count(definition, record, retried ? "retried" : "failed");
        if (!retried) {
            log.error(
                    "{} sent the record at {}-{}@{} to {} after its retries: {}",
                    definition.name(),
                    record.topic(),
                    record.partition(),
                    record.offset(),
                    target,
                    EventProcessor.describe(failure));
        }
    }

    private void hold(KafkaConsumer<byte[], byte[]> consumer, TopicPartition partition, long offset, long until) {
        consumer.seek(partition, offset);
        consumer.pause(List.of(partition));
        pausedUntil.put(partition, until);
    }

    private void resumeDue(KafkaConsumer<byte[], byte[]> consumer) {
        if (pausedUntil.isEmpty()) {
            return;
        }
        long now = clock.millis();
        List<TopicPartition> due = new ArrayList<>();
        pausedUntil.forEach((partition, until) -> {
            if (until <= now) {
                due.add(partition);
            }
        });
        if (!due.isEmpty()) {
            due.forEach(pausedUntil::remove);
            Set<TopicPartition> assigned = consumer.assignment();
            consumer.resume(due.stream().filter(assigned::contains).toList());
        }
    }

    /**
     * Rebuilds when asked, once this consumer holds every partition of its topics of facts: the start is committed first,
     * so a worker that dies before the projection is deleted reads everything again into the projection as it was, and
     * one that dies after it reads everything into the empty projection.
     */
    private void rebuild(KafkaConsumer<byte[], byte[]> consumer) {
        if (!rebuildRequested.get()) {
            return;
        }
        Set<TopicPartition> sources = new HashSet<>();
        int expected = 0;
        for (String topic : definition.sourceTopics()) {
            expected += consumer.partitionsFor(topic).size();
        }
        for (TopicPartition partition : consumer.assignment()) {
            if (definition.sourceTopics().contains(partition.topic())) {
                sources.add(partition);
            }
        }
        if (sources.isEmpty() || sources.size() < expected) {
            return;
        }
        Map<TopicPartition, Long> beginning = consumer.beginningOffsets(sources);
        Map<TopicPartition, Long> end = consumer.endOffsets(sources);
        Map<TopicPartition, OffsetAndMetadata> start = new HashMap<>();
        beginning.forEach((partition, offset) -> start.put(partition, new OffsetAndMetadata(offset)));
        consumer.commitSync(start);
        consumer.seekToBeginning(sources);
        Map<String, Long> targets = new HashMap<>();
        end.forEach((partition, offset) -> targets.put(partition.topic() + ":" + partition.partition(), offset));
        definition.rebuild().start(mapper.writeValueAsString(targets));
        rebuildTargets = new HashMap<>(end);
        rebuildRequested.set(false);
        log.info(
                "{} rebuilds from the start of {}, up to the offsets {}",
                definition.name(),
                definition.sourceTopics(),
                targets);
    }

    /** After a restart in the middle of a rebuild, its targets come back from the projection's state. */
    private void resumeRebuild() {
        if (definition.rebuild() == null || rebuildTargets != null) {
            return;
        }
        String targets = definition.rebuild().targets();
        if (targets == null) {
            return;
        }
        Map<String, Object> read = mapper.readValue(targets, new TypeReference<Map<String, Object>>() {});
        Map<TopicPartition, Long> parsed = new HashMap<>();
        read.forEach((key, value) -> {
            int colon = key.lastIndexOf(':');
            parsed.put(
                    new TopicPartition(key.substring(0, colon), Integer.parseInt(key.substring(colon + 1))),
                    ((Number) value).longValue());
        });
        rebuildTargets = parsed;
        log.info("{} goes on with the rebuild under way, up to the offsets {}", definition.name(), read);
    }

    private void finishRebuild(KafkaConsumer<byte[], byte[]> consumer) {
        if (rebuildTargets == null) {
            return;
        }
        Set<TopicPartition> assigned = consumer.assignment();
        for (Map.Entry<TopicPartition, Long> target : rebuildTargets.entrySet()) {
            if (!assigned.contains(target.getKey()) || consumer.position(target.getKey()) < target.getValue()) {
                return;
            }
        }
        definition.rebuild().finish();
        rebuildTargets = null;
        log.info("{} is rebuilt", definition.name());
    }

    private static long dueAt(ConsumerRecord<byte[], byte[]> record) {
        String due = EventProcessor.header(record, "retry-due-at");
        try {
            return due == null ? 0 : Long.parseLong(due);
        } catch (NumberFormatException malformed) {
            return 0;
        }
    }

    private void problem(RuntimeException failed) {
        String message = failed.getClass().getSimpleName() + ": " + failed.getMessage();
        if (lastProblem.getAndSet(message) == null) {
            log.warn("{} cannot consume now and keeps trying: {}", definition.name(), message);
        }
    }

    private void recovered() {
        if (lastProblem.getAndSet(null) != null) {
            log.info("{} consumes again", definition.name());
        }
    }

    private static void pause(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static Header text(String key, String value) {
        return new RecordHeader(key, value.getBytes(StandardCharsets.UTF_8));
    }

    /** Partitions taken away forget their pauses; the offsets were committed after each partition's records. */
    private final class Rebalance implements ConsumerRebalanceListener {

        @Override
        public void onPartitionsRevoked(Collection<TopicPartition> partitions) {
            partitions.forEach(pausedUntil::remove);
        }

        @Override
        public void onPartitionsAssigned(Collection<TopicPartition> partitions) {
            // Positions come from the committed offsets; nothing to do.
        }
    }
}
