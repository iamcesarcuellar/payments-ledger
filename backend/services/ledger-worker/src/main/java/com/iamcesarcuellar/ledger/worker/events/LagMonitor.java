package com.iamcesarcuellar.ledger.worker.events;

import com.iamcesarcuellar.ledger.common.events.ConsumerLagStore;
import com.iamcesarcuellar.ledger.common.events.ConsumerLagStore.PartitionLag;
import com.iamcesarcuellar.ledger.ledger.projection.MovementProjection;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.ListOffsetsResult.ListOffsetsResultInfo;
import org.apache.kafka.clients.admin.OffsetSpec;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.TopicPartitionInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Measures, every few seconds, how far behind each consumer is (ADR 85): for every partition of its topics of facts and
 * its retry topics, the offset its group has committed and the end of the partition; for its failed topic, what the
 * reprocess group has not read yet. It keeps the measurement in the database, for the API, and in the gauges
 * {@code ledger.events.consumer.lag}, {@code .retrying} and {@code .failed}, by consumer. It also measures what the
 * movements projection does not show yet.
 */
class LagMonitor {

    private static final Logger log = LoggerFactory.getLogger(LagMonitor.class);

    private final ConsumerRuntime runtime;
    private final ConsumerSettings settings;
    private final ConsumerLagStore store;
    private final MovementProjection projection;
    private final MeterRegistry meters;
    private final Clock clock;
    private final Map<String, AtomicLong[]> gauges = new ConcurrentHashMap<>();
    private Admin admin;
    private boolean failing;

    LagMonitor(
            ConsumerRuntime runtime,
            ConsumerSettings settings,
            ConsumerLagStore store,
            MovementProjection projection,
            MeterRegistry meters,
            Clock clock) {
        this.runtime = runtime;
        this.settings = settings;
        this.store = store;
        this.projection = projection;
        this.meters = meters;
        this.clock = clock;
    }

    @Scheduled(
            initialDelayString = "${ledger.events.consumers.lag-initial-delay:PT15S}",
            fixedDelayString = "${ledger.events.consumers.lag-interval:PT10S}")
    synchronized void measure() {
        try {
            projection.measure();
        } catch (RuntimeException failed) {
            log.warn("The movements projection could not be measured: {}", failed.getMessage());
        }
        try {
            if (admin == null) {
                admin = Admin.create(settings.admin());
            }
            List<PartitionLag> measured = new ArrayList<>();
            Instant now = clock.instant();
            for (ConsumerDefinition definition : runtime.definitions()) {
                measured.addAll(measure(definition, now));
            }
            store.record(measured);
            if (failing) {
                log.info("The consumers' lag is measured again");
                failing = false;
            }
        } catch (Exception failed) {
            if (!failing) {
                log.warn("The consumers' lag cannot be measured now: {}", failed.getMessage());
                failing = true;
            }
            if (admin != null) {
                admin.close(java.time.Duration.ofSeconds(1));
                admin = null;
            }
        }
    }

    private List<PartitionLag> measure(ConsumerDefinition definition, Instant now) throws Exception {
        List<String> read = new ArrayList<>(definition.sourceTopics());
        read.addAll(definition.retryTopics(settings.retryDelays().size()));
        Map<TopicPartition, OffsetAndMetadata> committed = admin.listConsumerGroupOffsets(definition.groupId())
                .partitionsToOffsetAndMetadata()
                .get(10, TimeUnit.SECONDS);
        Map<TopicPartition, OffsetAndMetadata> reprocessed = admin.listConsumerGroupOffsets(
                        definition.reprocessGroupId())
                .partitionsToOffsetAndMetadata()
                .get(10, TimeUnit.SECONDS);
        List<String> all = new ArrayList<>(read);
        all.add(definition.failedTopic());
        Map<String, TopicDescription> described =
                admin.describeTopics(all).allTopicNames().get(10, TimeUnit.SECONDS);
        Map<TopicPartition, OffsetSpec> latest = new HashMap<>();
        Map<TopicPartition, OffsetSpec> earliest = new HashMap<>();
        for (TopicDescription topic : described.values()) {
            for (TopicPartitionInfo partition : topic.partitions()) {
                TopicPartition key = new TopicPartition(topic.name(), partition.partition());
                latest.put(key, OffsetSpec.latest());
                earliest.put(key, OffsetSpec.earliest());
            }
        }
        Map<TopicPartition, ListOffsetsResultInfo> ends =
                admin.listOffsets(latest).all().get(10, TimeUnit.SECONDS);
        Map<TopicPartition, ListOffsetsResultInfo> starts =
                admin.listOffsets(earliest).all().get(10, TimeUnit.SECONDS);
        List<PartitionLag> lags = new ArrayList<>();
        long lag = 0;
        long retrying = 0;
        long failed = 0;
        for (Map.Entry<TopicPartition, ListOffsetsResultInfo> end : ends.entrySet()) {
            TopicPartition partition = end.getKey();
            boolean failedTopic = partition.topic().equals(definition.failedTopic());
            OffsetAndMetadata done = (failedTopic ? reprocessed : committed).get(partition);
            long start = starts.get(partition).offset();
            long position = done == null ? start : Math.max(start, done.offset());
            PartitionLag measured = new PartitionLag(
                    definition.name(),
                    partition.topic(),
                    partition.partition(),
                    position,
                    end.getValue().offset(),
                    now);
            lags.add(measured);
            if (failedTopic) {
                failed += measured.lag();
            } else if (definition.sourceTopics().contains(partition.topic())) {
                lag += measured.lag();
            } else {
                retrying += measured.lag();
            }
        }
        gauge(definition.name(), lag, retrying, failed);
        return lags;
    }

    private void gauge(String consumer, long lag, long retrying, long failed) {
        AtomicLong[] values = gauges.computeIfAbsent(consumer, name -> {
            AtomicLong[] created = {new AtomicLong(), new AtomicLong(), new AtomicLong()};
            Gauge.builder("ledger.events.consumer.lag", created[0], AtomicLong::get)
                    .description("Events of the topics of facts a consumer has not read yet")
                    .tag("consumer", name)
                    .register(meters);
            Gauge.builder("ledger.events.consumer.retrying", created[1], AtomicLong::get)
                    .description("Events waiting in a consumer's retry topics")
                    .tag("consumer", name)
                    .register(meters);
            Gauge.builder("ledger.events.consumer.failed", created[2], AtomicLong::get)
                    .description("Events in a consumer's failed topic that were not reprocessed")
                    .tag("consumer", name)
                    .register(meters);
            return created;
        });
        values[0].set(lag);
        values[1].set(retrying);
        values[2].set(failed);
    }
}
