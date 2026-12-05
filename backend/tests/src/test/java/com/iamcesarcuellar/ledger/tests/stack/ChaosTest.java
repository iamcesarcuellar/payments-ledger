package com.iamcesarcuellar.ledger.tests.stack;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Await;
import com.iamcesarcuellar.ledger.testing.EventSchemas;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.Stack;
import com.iamcesarcuellar.ledger.testing.StackScenario;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import com.iamcesarcuellar.ledger.testing.TestRun;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * Each event, one effect, with pieces of the stack killed under load (ADR 143). make test-stack starts this test, waits
 * for its mark that the load runs, and then kills, one at a time and at a moment drawn from the run's seed, Kafka, each
 * of the two API instances that relay the outbox, and the worker of each consumer, starting each again and waiting for
 * it; it also freezes one relay longer than its hold on a lane. Then it leaves its own mark, and this test stops the
 * load, waits for the stack to be quiet and checks: no fact lost (every event of the outbox in its topic, every write
 * the load was answered kept once), none applied twice (one mark per event and consumer, one movement per line, one
 * delivery per event and destination), nothing left in the outbox, the projection equal to the ledger, each account's
 * events in their order, every event following its schema, and the invariants of each organization.
 */
@Tag("stack-chaos")
class ChaosTest {

    private static final Path MARKS =
            Path.of(System.getProperty("ledger.tests.marks", "/workspace/tests/target/stack"));
    private static final Duration ATTEMPTS = Duration.ofMinutes(3);

    /** One organization of the load, with what the load moves money between. */
    private record Load(
            TestOrg organization,
            Api api,
            List<TestOrg.Wallet> customers,
            List<String> keys,
            TestOrg.Wallet merchant,
            String receiver,
            Map<UUID, UUID> destinations) {}

    private final Map<String, Set<String>> written = new ConcurrentHashMap<>();
    private final AtomicLong operations = new AtomicLong();
    private final AtomicLong retried = new AtomicLong();

    // Longer than the tests' default of ten minutes: each of its waits has its own limit (the stack quiet, every event
    // delivered, the invariants of each organization of the load, minutes each over its history), and the CI's job
    // bounds the whole run.
    @Test
    @Timeout(value = 45, unit = TimeUnit.MINUTES)
    void killedOneAtATimeUnderLoadTheStackLosesNothingAndAppliesNothingTwice() throws Exception {
        Instant started = Instant.now();
        List<Load> loads = new ArrayList<>();
        for (int index = 0; index < 3; index++) {
            loads.add(load());
        }
        Files.createDirectories(MARKS);
        Files.deleteIfExists(MARKS.resolve("kills-done"));
        Files.writeString(MARKS.resolve("load-started"), started.toString());
        Random random = new Random(TestRun.seed());
        int threads = TestRun.scaled(8, 16);
        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            List<Future<?>> running = new ArrayList<>();
            for (int thread = 0; thread < threads; thread++) {
                long seed = random.nextLong();
                running.add(pool.submit(() -> {
                    Random own = new Random(seed);
                    while (!Files.exists(MARKS.resolve("kills-done")) || operations.get() < 200) {
                        operate(loads.get(own.nextInt(loads.size())), own);
                    }
                    return null;
                }));
            }
            for (Future<?> thread : running) {
                thread.get();
            }
        }
        System.out.println("chaos load: " + operations.get() + " operations, " + retried.get()
                + " attempts sent again after a lost answer or a refused connection");
        Steps steps =
                new Steps(Files.getLastModifiedTime(MARKS.resolve("kills-done")).toInstant());
        steps.took("the load stopping");

        Stack.awaitQuiet(Duration.ofMinutes(4));
        steps.took("the stack quiet");
        everyWriteKeptOnce(loads);
        // The worker goes on producing events after the load (the bank's answers, the reconciliation): the events are
        // checked as of a cut, once everything written before it is published.
        Instant cut = Instant.now();
        Await.until(
                "every event written before " + cut + " published",
                Duration.ofMinutes(2),
                () -> Stack.jdbc()
                                .sql(
                                        "SELECT count(*) FROM common.outbox WHERE occurred_at < :cut AND published_at IS NULL")
                                .param("cut", java.sql.Timestamp.from(cut))
                                .query(Long.class)
                                .single()
                        == 0);
        steps.took("every write kept once and every event published");
        everyEventInItsTopicAndEachValid(started, cut);
        steps.took("every event in its topic");
        everyEventAppliedOncePerConsumer(started, cut);
        steps.took("every event applied once by each consumer");
        Map<String, List<String>> published = new java.util.LinkedHashMap<>();
        for (Load load : loads) {
            FlowsTest.everyFactOnceInTheProjection(load.organization().id);
            steps.took("each organization's projection");
            FlowsTest.everyEventOnceAsAVerifiedWebhook(load.organization().id, load.receiver());
            steps.took("its webhooks");
            for (TestOrg.Wallet wallet : load.customers()) {
                // The wallet's events written before the cut and published, in the outbox's order, which its topic
                // keeps. Every wallet's are read before the topic, so each of them is in it; the worker may write and
                // commit more of them meanwhile.
                published.put(
                        wallet.accountId().toString(),
                        Stack.jdbc()
                                .sql("""
                                        SELECT event_id::text FROM common.outbox
                                        WHERE topic = 'ledger.movements.v1' AND event_key = :key AND occurred_at < :cut
                                          AND published_at IS NOT NULL
                                        ORDER BY position""")
                                .param("key", wallet.accountId())
                                .param("cut", java.sql.Timestamp.from(cut))
                                .query(String.class)
                                .list());
            }
        }
        // The topic, read once for every wallet, after their events in the outbox.
        Map<String, List<String>> appeared = EventsTest.firstAppearances("ledger.movements.v1", published.keySet());
        published.forEach((account, events) -> assertThat(appeared.getOrDefault(account, List.of()).stream()
                        .filter(events::contains)
                        .toList())
                .as("the order of the events of " + account)
                .isEqualTo(events));
        steps.took("the wallets' order");
        for (Load load : loads) {
            StackScenario.invariantsHold(load.organization().id);
        }
        steps.took("each organization's invariants");
        System.out.println("chaos checks, after the last fault: " + steps);
    }

    /**
     * How long each step after the last fault took, a step met once per organization summed over them: where the time
     * of the run goes, in its summary.
     */
    private static final class Steps {

        private final Map<String, Duration> took = new java.util.LinkedHashMap<>();
        private Instant last;

        Steps(Instant lastFault) {
            this.last = lastFault;
        }

        void took(String step) {
            Instant now = Instant.now();
            took.merge(step, Duration.between(last, now), Duration::plus);
            last = now;
        }

        @Override
        public String toString() {
            List<String> steps = new ArrayList<>();
            took.forEach((step, duration) ->
                    steps.add(String.format(java.util.Locale.ROOT, "%s %.1f s", step, duration.toMillis() / 1000.0)));
            return String.join(", ", steps);
        }
    }

    /** An organization with three funded customers and a merchant with a key, a webhook destination and money at the bank. */
    private Load load() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String receiver = FlowsTest.receiverFor(api);
        List<TestOrg.Wallet> customers = new ArrayList<>();
        Map<UUID, UUID> destinations = new HashMap<>();
        for (int index = 0; index < 3; index++) {
            TestOrg.Wallet customer = organization.wallet("customer");
            organization.fund(customer, 500_000_000);
            customers.add(customer);
            // A destination carries the holder's identity document.
            api.put(
                            "/api/v1/wallets/" + customer.id() + "/holder/document",
                            Map.of("type", "cc", "number", "999000" + (1_000 + index)))
                    .expect(200);
            destinations.put(
                    customer.id(),
                    api.post(
                                    "/api/v1/wallets/" + customer.id() + "/payout-destinations",
                                    Map.of(
                                            "bankCode",
                                            "9001",
                                            "accountType",
                                            "savings",
                                            "accountNumber",
                                            StackScenario.accountNumber()),
                                    Keys.fresh())
                            .expect(201)
                            .id());
        }
        TestOrg.Wallet merchant = FlowsTest.merchant(organization);
        List<String> keys = List.of(StackScenario.mobileKey(api, merchant));
        StackScenario.deposit(StackScenario.participant(organization.id), 900_000_000);
        return new Load(organization, api, customers, keys, merchant, receiver, destinations);
    }

    /** One operation of the load: a transfer, a hold and its capture, a payment through the rail, or a payout and a cut. */
    private void operate(Load load, Random random) {
        TestOrg.Wallet from =
                load.customers().get(random.nextInt(load.customers().size()));
        TestOrg.Wallet to = load.customers().get(random.nextInt(load.customers().size()));
        switch (random.nextInt(10)) {
            case 0, 1, 2, 3 -> {
                if (!from.equals(to)) {
                    write(
                            load,
                            "entry",
                            "/api/v1/entries",
                            TestOrg.entryBody(
                                    "Chaos transfer",
                                    from.accountId(),
                                    to.accountId(),
                                    1_000 + random.nextInt(50_000)));
                }
            }
            case 4, 5 -> {
                String hold = write(
                        load,
                        "hold",
                        "/api/v1/holds",
                        Map.of(
                                "accountId",
                                from.accountId(),
                                "amount",
                                1_000 + random.nextInt(9_000),
                                "currency",
                                "COP",
                                "description",
                                "Chaos hold",
                                "expiresIn",
                                3_600));
                if (hold != null && random.nextBoolean()) {
                    write(
                            load,
                            "capture",
                            "/api/v1/holds/" + hold + "/capture",
                            Map.of(
                                    "amount",
                                    500,
                                    "destinations",
                                    List.of(Map.of("accountId", load.merchant().accountId(), "amount", 500))));
                }
            }
            case 6, 7 -> {
                try {
                    StackScenario.send(load.keys().getFirst(), 10_000 + random.nextInt(90_000));
                    operations.incrementAndGet();
                } catch (RuntimeException refused) {
                    // The rail itself is never killed; an order it refuses is part of the load, not a lost write.
                }
            }
            case 8 ->
                write(
                        load,
                        "payout",
                        "/api/v1/payouts",
                        Map.of(
                                "walletId",
                                from.id(),
                                "destinationId",
                                load.destinations().get(from.id()),
                                "amount",
                                100_000 + random.nextInt(100_000)));
            default -> {
                write(load, "batch", "/api/v1/payouts/batches", null);
                StackScenario.closeBankDay();
            }
        }
    }

    /**
     * One write, sent again with its key after every lost answer or refused connection until the API answers it; a
     * success is kept by kind, with the identifier it named. Answers that identifier, or null when it was refused.
     */
    private String write(Load load, String kind, String path, Object body) {
        String key = Keys.fresh();
        long deadline = System.nanoTime() + ATTEMPTS.toNanos();
        while (true) {
            try {
                Api.Reply reply = load.api().post(path, body, key);
                if ((reply.status() < 500 && reply.status() != 409)
                        || (reply.status() == 409 && !reply.problem().equals("idempotency-key-in-progress"))) {
                    operations.incrementAndGet();
                    if (reply.status() / 100 == 2
                            && reply.json() != null
                            && reply.json().has("id")) {
                        String id = reply.json().get("id").asString();
                        written.computeIfAbsent(kind, ignored -> ConcurrentHashMap.newKeySet())
                                .add(id);
                        return id;
                    }
                    return null;
                }
            } catch (UncheckedIOException lost) {
                // The answer was lost, or the connection refused: the same key again.
            }
            retried.incrementAndGet();
            if (System.nanoTime() > deadline) {
                throw new AssertionError("A " + kind + " was not answered in " + ATTEMPTS + " (key " + key + ")");
            }
            java.util.concurrent.locks.LockSupport.parkNanos(
                    Duration.ofMillis(250).toNanos());
        }
    }

    /** Every write the API answered with a success is in the database, once. */
    private void everyWriteKeptOnce(List<Load> loads) {
        Map<String, String> tables = Map.of(
                "entry",
                "ledger.entries",
                "hold",
                "ledger.holds",
                "payout",
                "payouts.payouts",
                "batch",
                "payouts.batches");
        written.forEach((kind, ids) -> {
            String table = tables.get(kind);
            if (table == null) {
                return;
            }
            List<String> found = Stack.jdbc()
                    .sql("SELECT id::text FROM " + table + " WHERE id = ANY(:ids)")
                    .param("ids", ids.stream().map(UUID::fromString).toArray(UUID[]::new))
                    .query(String.class)
                    .list();
            Set<String> missing = new LinkedHashSet<>(ids);
            found.forEach(missing::remove);
            assertThat(missing)
                    .as("the " + kind + " writes the API answered (" + ids.size() + "), and are not kept")
                    .isEmpty();
            assertThat(found)
                    .as("the " + kind + " writes the API answered, kept once")
                    .hasSize(ids.size());
        });
        assertThat(loads).isNotEmpty();
    }

    /** Every event the outbox kept since the load began is in its topic; every record of every topic follows its schema. */
    private static void everyEventInItsTopicAndEachValid(Instant since, Instant cut) {
        // The outbox first, its events before the cut that are published (Kafka confirmed them), so the topics read
        // after
        // hold them all. One written before the cut whose transaction committed late may not be published yet: the wait
        // for every event before the cut to be published catches one that never is.
        List<String[]> outbox = Stack.jdbc()
                .sql("""
                        SELECT event_id::text AS id, topic FROM common.outbox
                        WHERE occurred_at >= :since AND occurred_at < :cut AND published_at IS NOT NULL""")
                .param("since", java.sql.Timestamp.from(since))
                .param("cut", java.sql.Timestamp.from(cut))
                .query((row, number) -> new String[] {row.getString("topic"), row.getString("id")})
                .list();
        Map<String, Set<String>> inTopics = new HashMap<>();
        for (String topic : List.of(
                "ledger.movements.v1",
                "ledger.holds.v1",
                "ledger.payments.v1",
                "ledger.payouts.v1",
                "ledger.reconciliation.v1",
                "ledger.seals.v1")) {
            Set<String> ids = new LinkedHashSet<>();
            for (Stack.TopicRecord record : Stack.topic(topic)) {
                EventSchemas.require(record.value());
                ids.add(record.json().path("id").asString());
            }
            inTopics.put(topic, ids);
        }
        List<String> lost = new ArrayList<>();
        for (String[] event : outbox) {
            if (!inTopics.getOrDefault(event[0], Set.of()).contains(event[1])) {
                lost.add(event[0] + " " + event[1]);
            }
        }
        assertThat(outbox).as("the events the outbox kept during the load").isNotEmpty();
        assertThat(lost)
                .as("events of the outbox (" + outbox.size() + " before the cut) missing from their topic")
                .isEmpty();
    }

    /**
     * Each consumer marked each event of its topics written before the cut, once: the inbox keeps one mark per consumer
     * and event, and every event gets its mark, waited for while the consumers catch up with what came last.
     */
    private static void everyEventAppliedOncePerConsumer(Instant since, Instant cut) {
        Map<String, List<String>> consumers = Map.of(
                "movements-projection",
                List.of("ledger.movements.v1"),
                "reconciliation-movements",
                List.of("ledger.movements.v1"),
                "webhooks",
                List.of("ledger.payments.v1", "ledger.payouts.v1", "ledger.reconciliation.v1"));
        consumers.forEach((consumer, topics) -> {
            Map<String, Object> counts =
                    Await.value(consumer + " applying every event written before " + cut, Duration.ofMinutes(2), () -> {
                        Map<String, Object> now = Stack.jdbc()
                                .sql("""
                                        SELECT count(*) AS events,
                                               count(*) FILTER (WHERE NOT EXISTS (SELECT 1 FROM common.inbox i
                                                   WHERE i.consumer = :consumer AND i.event_id = o.event_id)) AS unmarked
                                        FROM common.outbox o
                                        WHERE o.topic = ANY(:topics) AND o.occurred_at >= :since AND o.occurred_at < :cut""")
                                .param("consumer", consumer)
                                .param("topics", topics.toArray(String[]::new))
                                .param("since", java.sql.Timestamp.from(since))
                                .param("cut", java.sql.Timestamp.from(cut))
                                .query()
                                .singleRow();
                        return Long.valueOf(0L).equals(now.get("unmarked")) ? now : null;
                    });
            assertThat((Long) counts.get("events"))
                    .as(consumer + ": events of its topics during the load")
                    .isPositive();
        });
    }

    static {
        try {
            Files.createDirectories(MARKS);
        } catch (IOException unwritable) {
            throw new UncheckedIOException(unwritable);
        }
    }
}
