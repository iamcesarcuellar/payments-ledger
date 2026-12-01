package com.iamcesarcuellar.ledger.worker.events;

import com.iamcesarcuellar.ledger.worker.events.EventProcessor.Outcome;
import com.iamcesarcuellar.ledger.worker.events.EventProcessor.Result;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.common.PartitionInfo;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.errors.TopicExistsException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import tools.jackson.databind.json.JsonMapper;

/**
 * The worker's consumers (ADR 76, 77, 83): one thread per consumer group, the producer that forwards what cannot be
 * applied to the retry and failed topics, and the operations: rebuild a projection, reprocess a consumer's failed topic,
 * switch a drill. The retry and failed topics are declared by code before the consumers start; the failed topics, like
 * the topics of facts, are kept for good, and the retry topics for a week.
 */
class ConsumerRuntime implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(ConsumerRuntime.class);

    /** What a reprocess did: records read, applied, copies of applied ones, and still failing (sent to the failed topic again). */
    record Reprocessed(String consumer, int read, int applied, int duplicates, int ignored, int stillFailing) {}

    private final List<ConsumerDefinition> definitions;
    private final ConsumerSettings settings;
    private final EventProcessor processor;
    private final JsonMapper mapper;
    private final java.time.Clock clock;
    private final AtomicReference<KafkaProducer<byte[], byte[]>> forwarder = new AtomicReference<>();
    private final Map<String, EventConsumer> consumers = new LinkedHashMap<>();
    private final List<Thread> threads = new ArrayList<>();
    private volatile boolean running;

    ConsumerRuntime(
            List<ConsumerDefinition> definitions,
            ConsumerSettings settings,
            EventProcessor processor,
            JsonMapper mapper,
            java.time.Clock clock) {
        this.definitions = definitions;
        this.settings = settings;
        this.processor = processor;
        this.mapper = mapper;
        this.clock = clock;
    }

    List<ConsumerDefinition> definitions() {
        return definitions;
    }

    @Override
    public void start() {
        running = true;
        Thread starter =
                Thread.ofPlatform().name("event-consumers-start").daemon(true).start(this::startConsumers);
        threads.add(starter);
    }

    /** Declares the retry and failed topics and makes the forwarder, retrying until Kafka answers; then starts the loops. */
    private void startConsumers() {
        int failures = 0;
        while (running) {
            try {
                declareTopics();
                forwarder.compareAndSet(null, new KafkaProducer<>(settings.producer()));
                break;
            } catch (RuntimeException notYet) {
                failures++;
                if (failures == 1) {
                    log.warn("The consumers wait for Kafka: {}", notYet.getMessage());
                }
                try {
                    Thread.sleep(Duration.ofSeconds(Math.min(30, 1L << Math.min(failures, 5))));
                } catch (InterruptedException interrupted) {
                    return;
                }
            }
        }
        synchronized (this) {
            for (ConsumerDefinition definition : definitions) {
                if (!running) {
                    return;
                }
                EventConsumer consumer = new EventConsumer(definition, settings, processor, forwarder, mapper, clock);
                consumers.put(definition.name(), consumer);
                threads.add(Thread.ofPlatform()
                        .name("event-consumer-" + definition.name())
                        .daemon(true)
                        .start(consumer));
            }
        }
        log.info("Consumers started: {}", consumers.keySet());
    }

    private void declareTopics() {
        try (Admin admin = Admin.create(settings.admin())) {
            List<NewTopic> topics = new ArrayList<>();
            for (ConsumerDefinition definition : definitions) {
                for (String retry :
                        definition.retryTopics(settings.retryDelays().size())) {
                    topics.add(new NewTopic(retry, 1, settings.replicationFactor())
                            .configs(Map.of(
                                    "retention.ms",
                                    Long.toString(Duration.ofDays(7).toMillis()))));
                }
                topics.add(new NewTopic(definition.failedTopic(), 1, settings.replicationFactor())
                        .configs(Map.of("retention.ms", "-1", "retention.bytes", "-1")));
            }
            admin.createTopics(topics).values().forEach((name, created) -> {
                try {
                    created.get(10, TimeUnit.SECONDS);
                } catch (java.util.concurrent.ExecutionException failed) {
                    if (!(failed.getCause() instanceof TopicExistsException)) {
                        throw new IllegalStateException(
                                "Topic " + name + " could not be declared: " + failed.getCause());
                    }
                } catch (java.util.concurrent.TimeoutException | InterruptedException late) {
                    throw new IllegalStateException("Topic " + name + " could not be declared in time");
                }
            });
        }
    }

    @Override
    public void stop() {
        running = false;
        synchronized (this) {
            consumers.values().forEach(EventConsumer::stop);
        }
        for (Thread thread : threads) {
            try {
                thread.join(Duration.ofSeconds(15));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
        KafkaProducer<byte[], byte[]> producer = forwarder.getAndSet(null);
        if (producer != null) {
            producer.close(Duration.ofSeconds(5));
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    /** Asks the consumer to rebuild its projection from the start of its topics; it does so on its own thread. */
    synchronized void rebuild(String consumer) {
        EventConsumer found = consumers.get(consumer);
        if (found == null) {
            throw new IllegalArgumentException("No running consumer is called " + consumer);
        }
        found.requestRebuild();
    }

    synchronized boolean rebuildPending(String consumer) {
        EventConsumer found = consumers.get(consumer);
        return found != null && found.rebuildPending();
    }

    /**
     * Applies once, through the consumer's inbox, every record of its failed topic not reprocessed yet, up to the end the
     * topic has now. What fails again goes back to the failed topic, with its new reason. One reprocess at a time.
     */
    synchronized Reprocessed reprocess(String consumer) {
        ConsumerDefinition definition = definitions.stream()
                .filter(candidate -> candidate.name().equals(consumer))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No consumer is called " + consumer));
        EventConsumer forwarding = Optional.ofNullable(consumers.get(consumer))
                .orElseThrow(() -> new IllegalStateException("The consumer " + consumer + " is not running yet"));
        int read = 0;
        int applied = 0;
        int duplicates = 0;
        int ignored = 0;
        int failing = 0;
        try (KafkaConsumer<byte[], byte[]> reader = new KafkaConsumer<>(
                settings.consumer(definition.reprocessGroupId(), "ledger-worker-reprocess-" + consumer))) {
            List<TopicPartition> partitions = new ArrayList<>();
            for (PartitionInfo info : reader.partitionsFor(definition.failedTopic())) {
                partitions.add(new TopicPartition(info.topic(), info.partition()));
            }
            reader.assign(partitions);
            Map<TopicPartition, Long> end = reader.endOffsets(partitions);
            Map<TopicPartition, OffsetAndMetadata> committed = reader.committed(new java.util.HashSet<>(partitions));
            for (TopicPartition partition : partitions) {
                OffsetAndMetadata from = committed.get(partition);
                if (from == null) {
                    reader.seekToBeginning(List.of(partition));
                } else {
                    reader.seek(partition, from.offset());
                }
            }
            long deadline = System.nanoTime() + Duration.ofMinutes(2).toNanos();
            while (System.nanoTime() < deadline && !reachedEnd(reader, partitions, end)) {
                ConsumerRecords<byte[], byte[]> records = reader.poll(Duration.ofMillis(500));
                Map<TopicPartition, OffsetAndMetadata> done = new HashMap<>();
                for (ConsumerRecord<byte[], byte[]> record : records) {
                    TopicPartition partition = new TopicPartition(record.topic(), record.partition());
                    if (record.offset() >= end.getOrDefault(partition, 0L)) {
                        continue;
                    }
                    read++;
                    Result result = processor.process(definition, record);
                    if (result.outcome() == Outcome.APPLIED) {
                        applied++;
                    } else if (result.outcome() == Outcome.DUPLICATE) {
                        duplicates++;
                    } else if (result.outcome() == Outcome.IGNORED) {
                        ignored++;
                    } else {
                        failing++;
                        forwarding.forward(record, settings.retryDelays().size(), result.failure());
                    }
                    done.put(partition, new OffsetAndMetadata(record.offset() + 1));
                }
                if (!done.isEmpty()) {
                    reader.commitSync(done);
                }
            }
        }
        log.info(
                "{} reprocessed its failed topic: {} read, {} applied, {} already applied, {} still failing",
                consumer,
                read,
                applied,
                duplicates,
                failing);
        return new Reprocessed(consumer, read, applied, duplicates, ignored, failing);
    }

    private static boolean reachedEnd(
            KafkaConsumer<byte[], byte[]> reader, List<TopicPartition> partitions, Map<TopicPartition, Long> end) {
        for (TopicPartition partition : partitions) {
            if (reader.position(partition) < end.getOrDefault(partition, 0L)) {
                return false;
            }
        }
        return true;
    }
}
