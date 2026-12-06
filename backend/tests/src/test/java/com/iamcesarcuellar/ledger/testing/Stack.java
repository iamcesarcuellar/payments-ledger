package com.iamcesarcuellar.ledger.testing;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.ListOffsetsResult;
import org.apache.kafka.clients.admin.OffsetSpec;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.consumer.OffsetAndMetadata;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;

/**
 * The stack under test (ADR 143), as its tests reach it from their runner on the stack's network: the API through the
 * panel's web server ({@link Api}), the simulator's own API, the workers' operations, the stack's database (read, and
 * written by the tests that need it) and its Kafka. Before anything else, the guard checks that the database is the
 * stack's: its server says {@code ledger.environment = stack}, which neither the development database nor any other
 * has.
 */
public final class Stack {

    /** A record of a topic, as a consumer reads it. */
    public record TopicRecord(
            String topic, int partition, long offset, String key, String value, Map<String, String> headers) {

        public JsonNode json() {
            return Api.JSON.readTree(value);
        }
    }

    private static final HttpClient HTTP = Api.client().build();
    /**
     * The simulator's own API: the stack's simulator by its name, or what the run names ({@code -Dledger.tests.simulator}):
     * the local cluster's, through its panel's /simulator, for the load of the rehearsal of a change of version.
     */
    private static final String SIMULATOR =
            System.getProperty("ledger.tests.simulator", "").isBlank()
                    ? "http://simulator:8080"
                    : System.getProperty("ledger.tests.simulator").strip();

    private static final String KAFKA = "kafka:9092";
    private static volatile JdbcClient jdbc;

    private Stack() {}

    /** Whether this run tests the stack (make test-stack sets the API's address). */
    public static boolean running() {
        return !System.getProperty("ledger.tests.api", "").isBlank();
    }

    /**
     * Whether this run reaches the stack's own database: the stack under test's runs do; the load of the rehearsal of a
     * change of version ({@code -Dledger.tests.database=cluster}) reaches the local cluster through its entrance only.
     */
    public static boolean withDatabase() {
        return running() && "stack".equals(System.getProperty("ledger.tests.database"));
    }

    /** The stack's database, after the guard: a few pooled connections that call themselves the stack's tests. */
    public static JdbcClient jdbc() {
        if (jdbc == null) {
            synchronized (Stack.class) {
                if (jdbc == null) {
                    HikariConfig config = new HikariConfig();
                    config.setJdbcUrl(
                            "jdbc:postgresql://postgres:5432/ledger?ApplicationName=payments-ledger-stack-tests");
                    config.setUsername("ledger");
                    config.setPassword(System.getenv().getOrDefault("LEDGER_DB_PASSWORD", "ledger-local-only"));
                    config.setMaximumPoolSize(6);
                    config.setPoolName("stack-tests");
                    HikariDataSource source = new HikariDataSource(config);
                    JdbcClient client = JdbcClient.create(source);
                    String environment = client.sql("SELECT current_setting('ledger.environment', true)")
                            .query(String.class)
                            .optional()
                            .orElse(null);
                    if (!"stack".equals(environment)) {
                        source.close();
                        throw new IllegalStateException("The database at postgres:5432 is not the stack under test "
                                + "(ledger.environment is " + environment + "): the stack's tests refuse it");
                    }
                    jdbc = client;
                }
            }
        }
        return jdbc;
    }

    /**
     * A read of the stack's own observability container (ADR 216): Prometheus on 9090, Tempo on 3200, Loki on 3100. The
     * query goes as given, already encoded.
     */
    public static Api.Reply observability(int port, String pathAndQuery) {
        return http("GET", "http://observability:" + port + pathAndQuery, null);
    }

    /** A request to the simulator's own API, answered as the tests' client answers. */
    public static Api.Reply simulator(String method, String path, Object body) {
        return http(method, SIMULATOR + path, body == null ? null : Api.JSON.writeValueAsString(body));
    }

    /** A POST to the simulator with a body of its own type and headers of its own (a participant's signature). */
    public static Api.Reply simulatorSigned(String path, byte[] body, String contentType, Map<String, String> headers) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(SIMULATOR + path))
                .timeout(Duration.ofSeconds(60))
                .header("Accept", "application/json, application/problem+json, application/xml")
                .header("Content-Type", contentType)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body));
        headers.forEach(request::header);
        return send(request, "POST " + path);
    }

    /** A request to the simulator's webhook receiver, as a ledger's worker delivers there (no headers of its own). */
    public static Api.Reply receiver(String name, byte[] body) {
        return send(
                HttpRequest.newBuilder(URI.create(SIMULATOR + "/webhooks/" + name))
                        .timeout(Duration.ofSeconds(60))
                        .header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofByteArray(body)),
                "POST /webhooks/" + name);
    }

    /**
     * An operation of a worker's management endpoint, inside the stack (the make targets' operations). It answers when it
     * has finished, and an evaluation of the invariants reads the organization's whole history (ADR 115), each of its
     * statements bounded by the product's own limit: after the chaos's load that takes more than a minute, so the
     * operation is given minutes, not the seconds of a request of the API.
     */
    public static Api.Reply worker(String service, String method, String path) {
        return workerWith(service, method, path, "Bearer " + OPERATIONS_TOKEN);
    }

    /** An operation of a worker, with the Authorization header given (or none): to see the token asked for. */
    public static Api.Reply workerWith(String service, String method, String path, String authorization) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://" + service + ":8080/actuator" + path))
                .timeout(WORKER_OPERATION)
                .header("Accept", "application/json, application/problem+json")
                .header("Content-Type", "application/json")
                .method(
                        method,
                        "POST".equals(method)
                                ? HttpRequest.BodyPublishers.ofString("{}", StandardCharsets.UTF_8)
                                : HttpRequest.BodyPublishers.noBody());
        if (authorization != null) {
            request.header("Authorization", authorization);
        }
        return send(request, method + " http://" + service + ":8080/actuator" + path);
    }

    /** The token of the stack's workers' operations (ADR 178): the stack's own, as compose gives it to both. */
    private static final String OPERATIONS_TOKEN =
            System.getenv().getOrDefault("LEDGER_WORKER_OPERATIONSTOKEN", "worker-operations-local-only");

    /** An evaluation, and the wait for another's to end first (the lease of five minutes), with room. */
    private static final Duration WORKER_OPERATION = Duration.ofMinutes(15);

    /** An operation of the worker that keeps the movements projection, and runs the make targets' operations. */
    public static Api.Reply worker(String method, String path) {
        return worker("worker", method, path);
    }

    private static Api.Reply http(String method, String url, String body) {
        return http(method, url, body, Duration.ofSeconds(60));
    }

    private static Api.Reply http(String method, String url, String body, Duration timeout) {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(url))
                .timeout(timeout)
                .header("Accept", "application/json, application/problem+json, application/xml");
        if (body != null) {
            request.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        } else {
            request.method(method, HttpRequest.BodyPublishers.noBody());
        }
        return send(request, method + " " + url);
    }

    private static Api.Reply send(HttpRequest.Builder request, String what) {
        String method = what.substring(0, what.indexOf(' '));
        String url = what.substring(what.indexOf(' ') + 1);
        try {
            HttpResponse<byte[]> response = HTTP.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
            byte[] bytes = response.body() == null ? new byte[0] : response.body();
            String type = response.headers().firstValue("Content-Type").orElse("");
            JsonNode json = bytes.length > 0 && type.contains("json") ? Api.JSON.readTree(bytes) : null;
            Api.Reply reply = new Api.Reply(response.statusCode(), response.headers(), bytes, json);
            ProblemsSeen.record(reply);
            return reply;
        } catch (IOException failed) {
            // The deepest cause, within a bound: a chain of causes may loop back on itself.
            Throwable cause = failed;
            for (int depth = 0; depth < 32 && cause.getCause() != null; depth++) {
                cause = cause.getCause();
            }
            throw new java.io.UncheckedIOException(
                    method + " " + url + " got no answer at " + Instant.now() + " (" + cause + ")", failed);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for " + method + " " + url, interrupted);
        }
    }

    /** Every record of a topic from its start to the end it had when the read began, in each partition's order. */
    public static List<TopicRecord> topic(String topic) {
        Properties config = new Properties();
        config.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA);
        config.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        config.put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, 2000);
        config.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        config.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        config.put(ConsumerConfig.CLIENT_ID_CONFIG, "stack-tests-reader");
        List<TopicRecord> records = new ArrayList<>();
        try (KafkaConsumer<String, String> consumer = new KafkaConsumer<>(config)) {
            List<TopicPartition> partitions = consumer.partitionsFor(topic, Duration.ofSeconds(30)).stream()
                    .map(info -> new TopicPartition(topic, info.partition()))
                    .toList();
            consumer.assign(partitions);
            consumer.seekToBeginning(partitions);
            Map<TopicPartition, Long> ends = consumer.endOffsets(partitions, Duration.ofSeconds(30));
            long deadline = System.nanoTime() + Duration.ofMinutes(2).toNanos();
            while (partitions.stream().anyMatch(partition -> consumer.position(partition) < ends.get(partition))) {
                if (System.nanoTime() > deadline) {
                    throw new AssertionError("The topic " + topic + " could not be read to its end in two minutes");
                }
                for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(500))) {
                    if (record.offset() < ends.get(new TopicPartition(record.topic(), record.partition()))) {
                        Map<String, String> headers = new TreeMap<>();
                        for (Header header : record.headers()) {
                            headers.put(
                                    header.key(),
                                    header.value() == null ? null : new String(header.value(), StandardCharsets.UTF_8));
                        }
                        records.add(new TopicRecord(
                                record.topic(),
                                record.partition(),
                                record.offset(),
                                record.key(),
                                record.value(),
                                headers));
                    }
                }
            }
        }
        return records;
    }

    /** The consumer groups of the stack's workers, and the topics of facts each one reads (ADR 76, 91). */
    public static final Map<String, List<String>> GROUP_TOPICS = Map.of(
            "ledger.movements-projection", List.of("ledger.movements.v1"),
            "ledger.webhooks", List.of("ledger.payments.v1", "ledger.payouts.v1", "ledger.reconciliation.v1"),
            "ledger.reconciliation-movements", List.of("ledger.movements.v1"));

    /** The consumer groups of the stack's workers. */
    public static final Set<String> GROUPS = GROUP_TOPICS.keySet();

    /**
     * What each consumer group still has to read, over every partition of the topics it reads: the end of each partition
     * minus the group's committed offset there (all of it when the group committed nothing). Zero when it has caught up.
     */
    public static Map<String, Long> lags(Set<String> groups) {
        Map<String, Long> lags = new TreeMap<>();
        Map<String, Object> config = new HashMap<>();
        config.put(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, KAFKA);
        config.put(AdminClientConfig.REQUEST_TIMEOUT_MS_CONFIG, 10_000);
        config.put(AdminClientConfig.DEFAULT_API_TIMEOUT_MS_CONFIG, 20_000);
        try (Admin admin = Admin.create(config)) {
            for (String group : groups) {
                Map<TopicPartition, OffsetSpec> latest = new HashMap<>();
                for (var description : admin.describeTopics(GROUP_TOPICS.get(group))
                        .allTopicNames()
                        .get(20, TimeUnit.SECONDS)
                        .values()) {
                    description
                            .partitions()
                            .forEach(partition -> latest.put(
                                    new TopicPartition(description.name(), partition.partition()),
                                    OffsetSpec.latest()));
                }
                Map<TopicPartition, ListOffsetsResult.ListOffsetsResultInfo> ends =
                        admin.listOffsets(latest).all().get(20, TimeUnit.SECONDS);
                Map<TopicPartition, OffsetAndMetadata> committed = admin.listConsumerGroupOffsets(group)
                        .partitionsToOffsetAndMetadata()
                        .get(20, TimeUnit.SECONDS);
                long lag = 0;
                for (Map.Entry<TopicPartition, ListOffsetsResult.ListOffsetsResultInfo> end : ends.entrySet()) {
                    OffsetAndMetadata at = committed.get(end.getKey());
                    lag += Math.max(0, end.getValue().offset() - (at == null ? 0 : at.offset()));
                }
                lags.put(group, lag);
            }
        } catch (ExecutionException | TimeoutException failed) {
            throw new IllegalStateException("Kafka did not answer the consumer groups' offsets: " + failed, failed);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
        return lags;
    }

    /**
     * Waits until the stack is quiet: nothing left in the outbox, every consumer group caught up, and no webhook delivery
     * waiting for an attempt that is due. Fails, saying what was left, if it is not within the limit.
     */
    public static void awaitQuiet(Duration limit) {
        Await.until("the outbox published, every consumer caught up and no delivery due", limit, () -> {
            long pending = jdbc().sql("SELECT count(*) FROM common.outbox WHERE published_at IS NULL")
                    .query(Long.class)
                    .single();
            if (pending > 0) {
                return false;
            }
            if (lags(GROUPS).values().stream().anyMatch(lag -> lag != 0)) {
                return false;
            }
            return jdbc().sql("""
                            SELECT count(*) FROM webhooks.deliveries d JOIN webhooks.endpoints e ON e.id = d.endpoint_id
                            WHERE d.status = 'pending' AND e.status = 'active' AND d.next_attempt_at <= now()""").query(Long.class).single() == 0;
        });
    }
}
