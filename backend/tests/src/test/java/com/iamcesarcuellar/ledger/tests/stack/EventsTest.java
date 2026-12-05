package com.iamcesarcuellar.ledger.tests.stack;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Await;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.Stack;
import com.iamcesarcuellar.ledger.testing.StackScenario;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import com.iamcesarcuellar.ledger.testing.TestRun;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * The events through real Kafka (ADR 143): a projection rebuilt from the start of its topic gives the fingerprint it
 * had; an event a consumer refuses goes through its retry topics to its failed one and the reprocess command applies it
 * once; and the events of one account reach their topic in the order their transactions wrote them.
 */
@Tag("stack")
class EventsTest {

    private static final String CONSUMER = "movements-projection";

    /**
     * The movements projection rebuilt from the start of its topic gives the same fingerprint, over the entries recorded
     * before the rebuild; while it rebuilds, an organization's invariants never fail on it: its rule waits.
     */
    @Test
    void aProjectionRebuiltFromItsTopicHasTheFingerprintItHad() {
        TestOrg organization = TestOrg.create();
        TestOrg.Wallet wallet = organization.wallet("customer");
        organization.fund(wallet, 300_000);
        organization.entry(wallet.accountId(), organization.account("payout_bank"), 100_000);
        Stack.awaitQuiet(StackScenario.WAIT);
        Instant before = Instant.now().minus(1, ChronoUnit.SECONDS);
        JsonNode original =
                Stack.worker("GET", "/events/fingerprint/" + before).expect(200).json();
        long generation = Stack.worker("GET", "/events")
                .expect(200)
                .json()
                .at("/movementsProjection/generation")
                .asLong();

        Stack.worker("POST", "/events/rebuild/" + CONSUMER + "/now").expect(200);
        Api.Reply during =
                Stack.worker("POST", "/invariants/" + organization.id).expect(200);
        assertThat(during.json().path("organizationsFailing").asLong())
                .as("no rule fails while the projection rebuilds: " + during.text())
                .isZero();
        Await.until("the projection rebuilt", StackScenario.WAIT, () -> {
            JsonNode state = Stack.worker("GET", "/events").expect(200).json().at("/movementsProjection");
            return "ready".equals(state.path("status").asString(null))
                    && state.path("generation").asLong() > generation;
        });
        Stack.awaitQuiet(StackScenario.WAIT);
        JsonNode rebuilt =
                Stack.worker("GET", "/events/fingerprint/" + before).expect(200).json();
        assertThat(rebuilt.path("movements").asLong())
                .isEqualTo(original.path("movements").asLong())
                .isPositive();
        assertThat(rebuilt.path("sha256").asString())
                .isEqualTo(original.path("sha256").asString());
        StackScenario.invariantsHold(organization.id);
    }

    /**
     * An event the projection refuses goes through its three retry topics, in order, to its failed topic and is not
     * applied; once the cause is gone, the reprocess command applies it once, and a second reprocess applies nothing.
     */
    @Test
    void aRefusedEventGoesThroughItsRetriesToTheFailedTopicAndIsReprocessedOnce() {
        TestOrg organization = TestOrg.create();
        TestOrg.Wallet wallet = organization.wallet("customer");
        Stack.worker("POST", "/events/drill/" + CONSUMER + "/" + organization.id)
                .expect(200);
        UUID entry;
        try {
            entry = organization.fund(wallet, 70_000);
            List<String> events = Stack.jdbc()
                    .sql("""
                            SELECT event_id::text FROM common.outbox
                            WHERE organization_id = :org AND event_type = 'movement.recorded' AND message LIKE :entry""")
                    .param("org", organization.id)
                    .param("entry", "%" + entry + "%")
                    .query(String.class)
                    .list();
            assertThat(events).hasSize(2);
            Await.until(
                    "the entry's two events in the failed topic",
                    StackScenario.WAIT,
                    () -> eventIds("ledger." + CONSUMER + ".failed").containsAll(events));
            for (int retry = 1; retry <= 3; retry++) {
                assertThat(eventIds("ledger." + CONSUMER + ".retry." + retry))
                        .as("retry topic " + retry)
                        .containsAll(events);
            }
            assertThat(movementsOf(entry)).as("not applied while refused").isZero();
        } finally {
            Stack.worker("POST", "/events/drill/" + CONSUMER + "/off").expect(200);
        }
        JsonNode first = Stack.worker("POST", "/events/reprocess/" + CONSUMER + "/all")
                .expect(200)
                .json()
                .path("result");
        assertThat(first.path("applied").asInt()).as("the reprocess: " + first).isGreaterThanOrEqualTo(2);
        assertThat(first.path("stillFailing").asInt()).isZero();
        assertThat(movementsOf(entry)).as("applied once").isEqualTo(2);
        JsonNode second = Stack.worker("POST", "/events/reprocess/" + CONSUMER + "/all")
                .expect(200)
                .json()
                .path("result");
        assertThat(second.path("applied").asInt())
                .as("a second reprocess: " + second)
                .isZero();
        assertThat(movementsOf(entry)).isEqualTo(2);
        StackScenario.invariantsHold(organization.id);
    }

    /**
     * The events of one account reach their topic in the order their transactions wrote them, with two relays
     * publishing at once: transfers at once between four wallets, each of which locks both, and in the topic of
     * movements the first appearance of each event of a wallet follows the event's position in the outbox.
     */
    @Test
    void theEventsOfOneAccountReachTheirTopicInTheirOrder() throws Exception {
        TestOrg organization = TestOrg.create();
        List<TestOrg.Wallet> wallets = new ArrayList<>();
        for (int wallet = 0; wallet < 4; wallet++) {
            wallets.add(organization.wallet("customer"));
            organization.fund(wallets.getLast(), 10_000_000);
        }
        Random random = new Random(TestRun.seed());
        int threads = 12;
        int perThread = TestRun.scaled(25, 100);
        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            List<Future<?>> done = new ArrayList<>();
            for (int thread = 0; thread < threads; thread++) {
                long seed = random.nextLong();
                done.add(pool.submit(() -> {
                    Random own = new Random(seed);
                    for (int transfer = 0; transfer < perThread; transfer++) {
                        TestOrg.Wallet from = wallets.get(own.nextInt(wallets.size()));
                        TestOrg.Wallet to = wallets.get(own.nextInt(wallets.size()));
                        if (from.equals(to)) {
                            continue;
                        }
                        organization
                                .api()
                                .post(
                                        "/api/v1/entries",
                                        TestOrg.entryBody(
                                                "Ordered transfer",
                                                from.accountId(),
                                                to.accountId(),
                                                100 + own.nextInt(900)),
                                        Keys.fresh())
                                .expect(201);
                    }
                    return null;
                }));
            }
            for (Future<?> future : done) {
                future.get();
            }
        }
        Stack.awaitQuiet(StackScenario.WAIT);
        Map<String, List<String>> written = new java.util.LinkedHashMap<>();
        for (TestOrg.Wallet wallet : wallets) {
            List<String> events = Stack.jdbc()
                    .sql("""
                            SELECT event_id::text FROM common.outbox
                            WHERE topic = 'ledger.movements.v1' AND event_key = :key ORDER BY position""")
                    .param("key", wallet.accountId())
                    .query(String.class)
                    .list();
            assertThat(events).as("the wallet's movements").hasSizeGreaterThan(10);
            written.put(wallet.accountId().toString(), events);
        }
        // The topic, read once for every wallet, after their events in the outbox.
        Map<String, List<String>> appeared = firstAppearances("ledger.movements.v1", written.keySet());
        written.forEach((account, events) -> assertThat(appeared.getOrDefault(account, List.of()))
                .as("the topic's order of the wallet " + account + "'s events")
                .isEqualTo(events));
        StackScenario.invariantsHold(organization.id);
    }

    /**
     * For each of the keys, its events in the order they first appear in the topic (a copy that comes later is left
     * out): the topic read once for them all.
     */
    static Map<String, List<String>> firstAppearances(String topic, Set<String> keys) {
        Map<String, Set<String>> seen = new HashMap<>();
        for (Stack.TopicRecord record : Stack.topic(topic)) {
            if (keys.contains(record.key())) {
                seen.computeIfAbsent(record.key(), ignored -> new LinkedHashSet<>())
                        .add(record.headers()
                                .getOrDefault(
                                        "event-id", record.json().path("id").asString()));
            }
        }
        Map<String, List<String>> appearances = new HashMap<>();
        seen.forEach((key, events) -> appearances.put(key, new ArrayList<>(events)));
        return appearances;
    }

    /** The identifiers of the events a topic holds. */
    static Set<String> eventIds(String topic) {
        Set<String> ids = new LinkedHashSet<>();
        Map<String, Integer> counts = new HashMap<>();
        for (Stack.TopicRecord record : Stack.topic(topic)) {
            String id = record.headers().get("event-id");
            ids.add(id != null ? id : record.json().path("id").asString());
            counts.merge(topic, 1, Integer::sum);
        }
        return ids;
    }

    private static long movementsOf(UUID entry) {
        return Stack.jdbc()
                .sql("SELECT count(*) FROM ledger.movements WHERE entry_id = :entry")
                .param("entry", entry)
                .query(Long.class)
                .single();
    }
}
