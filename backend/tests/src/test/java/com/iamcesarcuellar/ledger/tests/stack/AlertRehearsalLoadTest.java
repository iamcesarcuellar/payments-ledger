package com.iamcesarcuellar.ledger.tests.stack;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.StackScenario;
import com.iamcesarcuellar.ledger.testing.Synthetic;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import com.iamcesarcuellar.ledger.testing.TestRun;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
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
 *
 * <p>The same load runs through the local cluster's entrance during the rehearsal of a change of version (make
 * test-versions), with fewer threads ({@code -Dledger.tests.rehearsal.steady}), within the rate an API token is allowed
 * there. Every second it writes what it has counted so far into the marks' folder (rehearsal-figures), with how many
 * threads are in the middle of an operation, and every answer with a server error and every operation without an
 * answer into rehearsal-failures, with its instant: the rehearsal reads them to count what failed during each change.
 * While its pause mark exists (rehearsal-pause), no thread starts an operation: once the figures say none is busy, the
 * rehearsal evaluates the invariants on a ledger that stands still, and takes the mark away.
 */
@Tag("stack-alerts")
class AlertRehearsalLoadTest {

    private static final Path MARKS =
            Path.of(System.getProperty("ledger.tests.marks", "/workspace/tests/target/stack"));
    private static final int STEADY = Integer.getInteger("ledger.tests.rehearsal.steady", 12);
    private static final int SURGE = Math.max(STEADY, 48);

    private final AtomicLong answered = new AtomicLong();
    private final AtomicLong refused = new AtomicLong();
    private final AtomicLong failed = new AtomicLong();
    private final AtomicLong lost = new AtomicLong();
    /** The threads that may be in the middle of an operation: counted before each looks at the pause mark. */
    private final AtomicInteger busy = new AtomicInteger();

    private final Object failures = new Object();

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
        try (ScheduledExecutorService figures = Executors.newSingleThreadScheduledExecutor();
                ExecutorService pool = Executors.newFixedThreadPool(SURGE)) {
            ScheduledFuture<?> writing = figures.scheduleAtFixedRate(this::writeFigures, 0, 1, TimeUnit.SECONDS);
            List<Future<?>> running = new ArrayList<>();
            for (int thread = 0; thread < SURGE; thread++) {
                long seed = random.nextLong();
                boolean always = thread < STEADY;
                running.add(pool.submit(() -> {
                    Random own = new Random(seed);
                    while (!Files.exists(MARKS.resolve("rehearsal-done"))) {
                        busy.incrementAndGet();
                        try {
                            if (!Files.exists(MARKS.resolve("rehearsal-pause"))
                                    && (always || Files.exists(MARKS.resolve("rehearsal-surge")))) {
                                operate(load, own);
                            }
                        } finally {
                            busy.decrementAndGet();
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
            writing.cancel(false);
            figures.shutdown();
        }
        writeFigures();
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
            // A destination carries the holder's identity document: drawn, as every value a run uses, from the
            // documents' own block (ADR 151), not from the accounts'.
            api.put(
                            "/api/v1/wallets/" + customer.id() + "/holder/document",
                            Map.of("type", "cc", "number", Synthetic.document()))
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
            String reason =
                    String.valueOf(away.getMessage()).lines().findFirst().orElse("");
            note("lost", away.getClass().getSimpleName() + " " + reason.substring(0, Math.min(reason.length(), 160)));
        }
    }

    private void count(Api.Reply reply) {
        if (reply.status() >= 500) {
            failed.incrementAndGet();
            note("failed", reply.status() + " " + reply.problem());
        } else if (reply.status() >= 400) {
            refused.incrementAndGet();
        } else {
            answered.incrementAndGet();
        }
    }

    /** What the load has counted so far, replaced at once so that a reader never sees half of it. */
    private void writeFigures() {
        String figures = "at=" + Instant.now().toEpochMilli() + " answered=" + answered.get() + " refused="
                + refused.get() + " failed=" + failed.get() + " lost=" + lost.get() + " busy=" + busy.get() + "\n";
        try {
            Path next = MARKS.resolve("rehearsal-figures.next");
            Files.writeString(next, figures, StandardCharsets.UTF_8);
            Files.move(
                    next,
                    MARKS.resolve("rehearsal-figures"),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException unwritable) {
            System.out.println("alert rehearsal load: its figures could not be written: " + unwritable.getMessage());
        }
    }

    /** An operation that failed or got no answer, with its instant in milliseconds, one line each. */
    private void note(String outcome, String detail) {
        String line = Instant.now().toEpochMilli() + " " + outcome + " " + detail.replace('\n', ' ') + "\n";
        synchronized (failures) {
            try {
                Files.writeString(
                        MARKS.resolve("rehearsal-failures"),
                        line,
                        StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE,
                        StandardOpenOption.APPEND);
            } catch (IOException unwritable) {
                System.out.println("alert rehearsal load: a failure could not be noted: " + unwritable.getMessage());
            }
        }
    }
}
