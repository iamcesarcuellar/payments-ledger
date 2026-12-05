package com.iamcesarcuellar.ledger.tests.stack;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.StackScenario;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import com.iamcesarcuellar.ledger.testing.TestRun;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.LockSupport;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * The load of the rehearsal of the alerts (make test-alerts, ADR 213): one organization moves money without pause, by the
 * operations the objectives judge (entries, holds and their captures, payments through the rail, payouts and their
 * batches) until the rehearsal leaves its mark that it is done. The rehearsal provokes its faults meanwhile (the
 * simulator stopped, an invariant broken in the test database, a consumer's drill, a lane stopped, the workers stopped,
 * the database frozen), so an answer refused or lost is the point and never a failure of this test: it counts them. Its
 * first mark names a wallet's account for the rehearsal's own steps. While the rehearsal's surge
 * mark exists, four times as many threads send at once: more requests than an API instance has connections to its
 * database. It fails only if nothing it sent was answered well.
 */
@Tag("stack-alerts")
class AlertRehearsalLoadTest {

    private static final Path MARKS =
            Path.of(System.getProperty("ledger.tests.marks", "/workspace/tests/target/stack"));
    private static final int STEADY = 12;
    private static final int SURGE = 48;

    private final AtomicLong answered = new AtomicLong();
    private final AtomicLong refused = new AtomicLong();
    private final AtomicLong failed = new AtomicLong();
    private final AtomicLong lost = new AtomicLong();

    private record Load(
            Api api,
            List<TestOrg.Wallet> customers,
            TestOrg.Wallet merchant,
            String key,
            Map<UUID, UUID> destinations) {}

    @Test
    @Timeout(value = 90, unit = TimeUnit.MINUTES)
    void movesMoneyUntilTheRehearsalIsDone() throws Exception {
        Load load = load();
        Files.createDirectories(MARKS);
        Files.writeString(
                MARKS.resolve("rehearsal-load"),
                "account=" + load.customers().getFirst().accountId() + "\n");
        Random random = new Random(TestRun.seed());
        try (ExecutorService pool = Executors.newFixedThreadPool(SURGE)) {
            List<Future<?>> running = new ArrayList<>();
            for (int thread = 0; thread < SURGE; thread++) {
                long seed = random.nextLong();
                boolean always = thread < STEADY;
                running.add(pool.submit(() -> {
                    Random own = new Random(seed);
                    while (!Files.exists(MARKS.resolve("rehearsal-done"))) {
                        if (always || Files.exists(MARKS.resolve("rehearsal-surge"))) {
                            operate(load, own);
                        }
                        // About four operations a second per thread: a steady flow the objectives can judge.
                        LockSupport.parkNanos(Duration.ofMillis(250).toNanos());
                    }
                    return null;
                }));
            }
            for (Future<?> thread : running) {
                thread.get();
            }
        }
        System.out.println("alert rehearsal load: " + answered.get() + " operations answered well, " + refused.get()
                + " refused for the caller, " + failed.get() + " answered with a server error, " + lost.get()
                + " without an answer");
        assertThat(answered.get())
                .as("operations answered well over the rehearsal")
                .isPositive();
    }

    /** An organization with two funded customers, each with a payout destination, and a merchant with a key. */
    private static Load load() {
        TestOrg created = TestOrg.create();
        Api api = created.api();
        List<TestOrg.Wallet> customers = new ArrayList<>();
        Map<UUID, UUID> destinations = new HashMap<>();
        for (int index = 0; index < 2; index++) {
            TestOrg.Wallet customer = created.wallet("customer");
            created.fund(customer, 2_000_000_000);
            customers.add(customer);
            // A destination carries the holder's identity document: drawn, as every value a run uses.
            api.put(
                            "/api/v1/wallets/" + customer.id() + "/holder/document",
                            Map.of("type", "cc", "number", StackScenario.accountNumber()))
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
        TestOrg.Wallet merchant = FlowsTest.merchant(created);
        String key = StackScenario.mobileKey(api, merchant);
        StackScenario.deposit(StackScenario.participant(created.id), 900_000_000);
        return new Load(api, customers, merchant, key, destinations);
    }

    /** One operation: a transfer, a hold and its capture, a payment through the rail, or a payout or a batch of them. */
    private void operate(Load load, Random random) {
        int index = random.nextInt(load.customers().size());
        TestOrg.Wallet from = load.customers().get(index);
        TestOrg.Wallet to = load.customers().get((index + 1) % load.customers().size());
        try {
            switch (random.nextInt(10)) {
                case 0, 1, 2, 3 ->
                    count(load.api()
                            .post(
                                    "/api/v1/entries",
                                    TestOrg.entryBody(
                                            "Rehearsal transfer",
                                            from.accountId(),
                                            to.accountId(),
                                            1_000 + random.nextInt(50_000)),
                                    Keys.fresh()));
                case 4, 5 -> {
                    Api.Reply hold = load.api()
                            .post(
                                    "/api/v1/holds",
                                    Map.of(
                                            "accountId",
                                            from.accountId(),
                                            "amount",
                                            1_000 + random.nextInt(9_000),
                                            "currency",
                                            "COP",
                                            "description",
                                            "Rehearsal hold",
                                            "expiresIn",
                                            3_600),
                                    Keys.fresh());
                    count(hold);
                    if (hold.status() / 100 == 2) {
                        count(load.api()
                                .post(
                                        "/api/v1/holds/" + hold.id() + "/capture",
                                        Map.of(
                                                "amount",
                                                500,
                                                "destinations",
                                                List.of(Map.of(
                                                        "accountId",
                                                        load.merchant().accountId(),
                                                        "amount",
                                                        500))),
                                        Keys.fresh()));
                    }
                }
                case 6, 7 -> {
                    StackScenario.send(load.key(), 10_000 + random.nextInt(90_000));
                    answered.incrementAndGet();
                }
                case 8 ->
                    count(load.api()
                            .post(
                                    "/api/v1/payouts",
                                    Map.of(
                                            "walletId",
                                            from.id(),
                                            "destinationId",
                                            load.destinations().get(from.id()),
                                            "amount",
                                            // From COP 1,000, the smallest payout, as the chaos's.
                                            100_000 + random.nextInt(100_000)),
                                    Keys.fresh()));
                default -> {
                    count(load.api().post("/api/v1/payouts/batches", null, Keys.fresh()));
                    StackScenario.closeBankDay();
                }
            }
        } catch (RuntimeException | AssertionError away) {
            // A lost answer, a refused connection, or the rail or the bank refusing an order while a fault lasts.
            lost.incrementAndGet();
        }
    }

    private void count(Api.Reply reply) {
        if (reply.status() >= 500) {
            failed.incrementAndGet();
        } else if (reply.status() >= 400) {
            refused.incrementAndGet();
        } else {
            answered.incrementAndGet();
        }
    }
}
