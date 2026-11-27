package com.iamcesarcuellar.ledger.api.events;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * How the relay publishes ({@code ledger.events.relay}), and the producer it uses: idempotent, acknowledged by every
 * in-sync replica, at most five requests in flight so that a retry never reorders a partition, and short timeouts so
 * that a round never holds its lane for long (ADR 74).
 *
 * @param bootstrapServers   where Kafka is
 * @param threads            relay threads in this instance; each publishes one lane at a time
 * @param batchSize          events of a lane published per round
 * @param pollInterval       how long a thread waits when no lane has anything to publish
 * @param confirmLimit       how long a round waits for Kafka's confirmations
 * @param holdLimit          the longest a round's transaction may sit idle before PostgreSQL ends it, a safety net
 * @param maxBackoff         the longest wait between two rounds after failures (Kafka away)
 * @param measureInterval    how often the outbox's pending events are counted for the gauges
 * @param replicationFactor  replicas of each topic the relay declares
 * @param minInsyncReplicas  replicas that must have an event before Kafka confirms it
 */
@ConfigurationProperties("ledger.events.relay")
public record RelaySettings(String bootstrapServers, Integer threads, Integer batchSize, Duration pollInterval,
        Duration confirmLimit, Duration holdLimit, Duration maxBackoff, Duration measureInterval, Short replicationFactor,
        Integer minInsyncReplicas) {

    public RelaySettings {
        bootstrapServers = bootstrapServers == null || bootstrapServers.isBlank() ? "localhost:9092" : bootstrapServers;
        threads = threads == null ? 2 : threads;
        batchSize = batchSize == null ? 500 : batchSize;
        pollInterval = pollInterval == null ? Duration.ofMillis(200) : pollInterval;
        confirmLimit = confirmLimit == null ? Duration.ofSeconds(20) : confirmLimit;
        holdLimit = holdLimit == null ? Duration.ofSeconds(60) : holdLimit;
        maxBackoff = maxBackoff == null ? Duration.ofSeconds(30) : maxBackoff;
        measureInterval = measureInterval == null ? Duration.ofSeconds(5) : measureInterval;
        replicationFactor = replicationFactor == null ? 1 : replicationFactor;
        minInsyncReplicas = minInsyncReplicas == null ? 1 : minInsyncReplicas;
    }

    KafkaProducer<byte[], byte[]> newProducer() {
        Map<String, Object> config = new HashMap<>();
        config.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        config.put(ProducerConfig.CLIENT_ID_CONFIG, "ledger-api-relay");
        config.put(ProducerConfig.ACKS_CONFIG, "all");
        config.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        config.put(ProducerConfig.MAX_IN_FLIGHT_REQUESTS_PER_CONNECTION, 5);
        config.put(ProducerConfig.LINGER_MS_CONFIG, 5);
        config.put(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, 5_000);
        config.put(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, 15_000);
        config.put(ProducerConfig.MAX_BLOCK_MS_CONFIG, 5_000);
        config.put(ProducerConfig.BUFFER_MEMORY_CONFIG, 8L * 1024 * 1024);
        config.put(ProducerConfig.RECONNECT_BACKOFF_MAX_MS_CONFIG, 10_000);
        config.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, ByteArraySerializer.class);
        config.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, ByteArraySerializer.class);
        return new KafkaProducer<>(config);
    }

    Map<String, Object> adminConfig() {
        Map<String, Object> config = new HashMap<>();
        config.put("bootstrap.servers", bootstrapServers);
        config.put("client.id", "ledger-api-topics");
        config.put("request.timeout.ms", 5_000);
        config.put("default.api.timeout.ms", 10_000);
        config.put("reconnect.backoff.max.ms", 10_000);
        return config;
    }
}
