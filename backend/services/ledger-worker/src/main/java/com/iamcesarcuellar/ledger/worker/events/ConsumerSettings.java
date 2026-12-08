package com.iamcesarcuellar.ledger.worker.events;

import com.iamcesarcuellar.ledger.common.events.KafkaSecurity;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * How the worker consumes events ({@code ledger.events.consumers}): where Kafka is, the waits of the retry topics, how
 * often lag is measured, and the clients it uses. Consumers commit by hand, after each effect has committed (ADR 76);
 * the producer that forwards to the retry and failed topics is idempotent and acknowledged by every in-sync replica.
 *
 * @param bootstrapServers  where Kafka is
 * @param retryDelays       the wait of each retry topic, in order: an event that fails goes to the first, then to the
 *                          next, and to the failed topic after the last (ADR 77)
 * @param pollTimeout       how long a poll waits for records
 * @param lagInterval       how often the lag of every consumer is measured and kept
 * @param replicationFactor replicas of the retry and failed topics the worker declares
 * @param drills            whether the drill faults may be switched on (the local stack only)
 * @param names             the consumers this worker runs, by name; every one when empty (ADR 144)
 * @param security          how the brokers are reached: in the clear unless it says otherwise (ADR 238)
 */
@ConfigurationProperties("ledger.events.consumers")
public record ConsumerSettings(
        String bootstrapServers,
        List<Duration> retryDelays,
        Duration pollTimeout,
        Duration lagInterval,
        Short replicationFactor,
        Boolean drills,
        List<String> names,
        KafkaSecurity security) {

    public ConsumerSettings {
        bootstrapServers = bootstrapServers == null || bootstrapServers.isBlank() ? "localhost:9092" : bootstrapServers;
        retryDelays = retryDelays == null || retryDelays.isEmpty()
                ? List.of(Duration.ofSeconds(5), Duration.ofSeconds(20), Duration.ofMinutes(1))
                : List.copyOf(retryDelays);
        pollTimeout = pollTimeout == null ? Duration.ofMillis(500) : pollTimeout;
        lagInterval = lagInterval == null ? Duration.ofSeconds(10) : lagInterval;
        replicationFactor = replicationFactor == null ? 1 : replicationFactor;
        drills = drills != null && drills;
        names = names == null
                ? List.of()
                : names.stream()
                        .map(String::strip)
                        .filter(name -> !name.isEmpty())
                        .toList();
        security = security == null ? KafkaSecurity.NONE : security;
    }

    /** Whether this worker runs the consumer of that name. */
    boolean runs(String name) {
        return names.isEmpty() || names.contains(name);
    }

    Map<String, Object> consumer(String groupId, String clientId) {
        Map<String, Object> config = new HashMap<>();
        config.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        config.put(ConsumerConfig.GROUP_ID_CONFIG, groupId);
        config.put(ConsumerConfig.CLIENT_ID_CONFIG, clientId);
        config.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        config.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        // A worker killed outright does not say it leaves: its partitions wait for it this long, and no worker
        // reads them meanwhile, not even itself once it is back (ADR 270).
        config.put(ConsumerConfig.SESSION_TIMEOUT_MS_CONFIG, 15_000);
        config.put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, 200);
        config.put(ConsumerConfig.FETCH_MAX_BYTES_CONFIG, 4 * 1024 * 1024);
        config.put(ConsumerConfig.MAX_PARTITION_FETCH_BYTES_CONFIG, 1024 * 1024);
        config.put(ConsumerConfig.RECONNECT_BACKOFF_MAX_MS_CONFIG, 10_000);
        config.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, ByteArrayDeserializer.class);
        config.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ByteArrayDeserializer.class);
        config.putAll(security.clientSettings());
        return config;
    }

    Map<String, Object> producer() {
        Map<String, Object> config = new HashMap<>();
        config.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        config.put(ProducerConfig.CLIENT_ID_CONFIG, "ledger-worker-forwarder");
        config.put(ProducerConfig.ACKS_CONFIG, "all");
        config.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        config.put(ProducerConfig.MAX_IN_FLIGHT_REQUESTS_PER_CONNECTION, 5);
        config.put(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, 5_000);
        config.put(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, 15_000);
        config.put(ProducerConfig.MAX_BLOCK_MS_CONFIG, 5_000);
        config.put(ProducerConfig.BUFFER_MEMORY_CONFIG, 4L * 1024 * 1024);
        config.put(ProducerConfig.RECONNECT_BACKOFF_MAX_MS_CONFIG, 10_000);
        config.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, ByteArraySerializer.class);
        config.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, ByteArraySerializer.class);
        config.putAll(security.clientSettings());
        return config;
    }

    Map<String, Object> admin() {
        Map<String, Object> config = new HashMap<>();
        config.put("bootstrap.servers", bootstrapServers);
        config.put("client.id", "ledger-worker-events");
        config.put("request.timeout.ms", 5_000);
        config.put("default.api.timeout.ms", 10_000);
        config.put("reconnect.backoff.max.ms", 10_000);
        config.putAll(security.clientSettings());
        return config;
    }
}
