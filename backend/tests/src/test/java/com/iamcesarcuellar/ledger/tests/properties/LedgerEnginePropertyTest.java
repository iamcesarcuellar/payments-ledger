package com.iamcesarcuellar.ledger.tests.properties;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Footprint;
import com.iamcesarcuellar.ledger.testing.Invariants;
import com.iamcesarcuellar.ledger.testing.Jobs;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.Property;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * The ledger's engine: for any sequence of entries, holds, captures, releases, expiries and reversals over a few
 * accounts (three wallets that may not go negative and the payout bank, which may), every operation the API accepts or
 * refuses is the one a plain model in memory accepts or refuses; a refused one leaves nothing written; after every step
 * the balance, what is held and what is available of every account are the model's; and at the end every invariant of
 * the product holds. The clock stands still during a sequence and moves only when the sequence says so.
 */
@Tag("properties")
class LedgerEnginePropertyTest {

    /** One step of a sequence, drawn before anything runs; it is resolved against the model when it runs. */
    record Step(String kind, int from, int to, long amount, int pick, int seconds) {
        @Override
        public String toString() {
            return kind + "(" + from + "→" + to + ", " + amount + ", pick " + pick + ", " + seconds + " s)";
        }
    }

    private static final int WALLETS = 3;

    @AfterEach
    void resume() {
        TestApplication.CLOCK.resume();
    }

    @Test
    void everyStepEndsAsTheModelSaysAndNothingRefusedLeavesATrace() {
        Property.of("sequences of the ledger's engine", LedgerEnginePropertyTest::sequence)
                .cases(10, 60)
                .check(LedgerEnginePropertyTest::run);
    }

    private static List<Step> sequence(SplittableRandom random) {
        List<Step> steps = new ArrayList<>();
        int length = 15 + random.nextInt(20);
        for (int index = 0; index < length; index++) {
            int choice = random.nextInt(100);
            String kind = choice < 30
                    ? "entry"
                    : choice < 40
                            ? "split"
                            : choice < 55
                                    ? "hold"
                                    : choice < 65
                                            ? "capture"
                                            : choice < 72
                                                    ? "release"
                                                    : choice < 80
                                                            ? "reverse"
                                                            : choice < 86
                                                                    ? "time"
                                                                    : choice < 92
                                                                            ? "unbalanced"
                                                                            : choice < 96 ? "zero" : "reverse-again";
            steps.add(new Step(
                    kind,
                    random.nextInt(WALLETS + 1),
                    random.nextInt(WALLETS + 1),
                    Property.between(random, 1L, 600_000L),
                    random.nextInt(1000),
                    Property.pick(random, List.of(30, 59, 60, 61, 3600, 86_400))));
        }
        return steps;
    }

    /** The model: what each account holds in its own normal orientation, and each hold and entry. */
    private static final class Model {
        final long[] balance = new long[WALLETS + 1];
        final long[] held = new long[WALLETS + 1];
        final List<Hold> holds = new ArrayList<>();
        final List<Entry> entries = new ArrayList<>();
        Instant now;

        long available(int account) {
            return balance[account] - held[account];
        }

        /** Account 0 is the payout bank, an asset that may go negative; the others are wallets. */
        boolean constrained(int account) {
            return account != 0;
        }

        /** Debiting raises an asset and lowers a wallet (a liability); crediting the reverse. */
        void post(int account, String side, long amount) {
            boolean raises = account == 0 ? side.equals("debit") : side.equals("credit");
            balance[account] += raises ? amount : -amount;
        }

        boolean lowers(int account, String side) {
            return account == 0 ? side.equals("credit") : side.equals("debit");
        }
    }

    private record Hold(UUID id, int account, long amount, Instant expiresAt, String[] status) {}

    private record Entry(UUID id, List<Object[]> lines, boolean reversal, boolean[] reversed) {}

    private static void run(List<Step> steps) {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID[] accounts = new UUID[WALLETS + 1];
        accounts[0] = organization.account("payout_bank");
        for (int index = 1; index <= WALLETS; index++) {
            accounts[index] = organization.wallet("customer").accountId();
        }
        Model model = new Model();
        model.now = TestApplication.CLOCK.freeze();
        for (int index = 1; index <= WALLETS; index++) {
            long seed = 100_000L * index;
            api.post("/api/v1/entries", TestOrg.entryBody("Opening", accounts[0], accounts[index], seed), Keys.fresh())
                    .expect(201);
            model.post(0, "debit", seed);
            model.post(index, "credit", seed);
        }
        int number = 0;
        for (Step step : steps) {
            number++;
            Footprint before = Footprint.of(organization.id);
            boolean refused = apply(step, api, accounts, model);
            if (refused) {
                assertThat(Footprint.of(organization.id))
                        .as("step " + number + " " + step + " was refused and left nothing")
                        .isEqualTo(before);
            }
            compare(api, accounts, model, number, step);
        }
        Invariants.hold(organization.id);
    }

    /** Runs the step through the API and the model; answers whether both refused it. */
    private static boolean apply(Step step, Api api, UUID[] accounts, Model model) {
        switch (step.kind()) {
            case "entry", "split", "unbalanced", "zero" -> {
                int from = step.from();
                int to = step.to() == from ? (from + 1) % (WALLETS + 1) : step.to();
                long amount = step.kind().equals("zero") ? 0 : step.amount();
                List<Map<String, Object>> lines = new ArrayList<>();
                List<Object[]> modelLines = new ArrayList<>();
                lines.add(line(accounts[from], "debit", amount));
                modelLines.add(new Object[] {from, "debit", amount});
                if (step.kind().equals("split") && amount > 1) {
                    int third = (to + 1) % (WALLETS + 1) == from ? (to + 2) % (WALLETS + 1) : (to + 1) % (WALLETS + 1);
                    long first = amount / 2;
                    lines.add(line(accounts[to], "credit", first));
                    lines.add(line(accounts[third], "credit", amount - first));
                    modelLines.add(new Object[] {to, "credit", first});
                    modelLines.add(new Object[] {third, "credit", amount - first});
                } else {
                    long credited = step.kind().equals("unbalanced") ? amount + 1 : amount;
                    lines.add(line(accounts[to], "credit", credited));
                    modelLines.add(new Object[] {to, "credit", credited});
                }
                Api.Reply reply = api.post(
                        "/api/v1/entries", Map.of("description", "Generated entry", "lines", lines), Keys.fresh());
                String expected = expectedEntry(model, modelLines, step.kind());
                if (expected != null) {
                    assertThat(reply.status()).as(step + " → " + reply.text()).isIn(400, 422);
                    assertThat(reply.problem()).as(step + " → " + reply.text()).isEqualTo(expected);
                    return true;
                }
                reply.expect(201);
                for (Object[] line : modelLines) {
                    model.post((int) line[0], (String) line[1], (long) line[2]);
                }
                model.entries.add(new Entry(reply.id(), modelLines, false, new boolean[1]));
                return false;
            }
            case "hold" -> {
                int account = 1 + step.from() % WALLETS;
                int seconds = Math.max(60, step.seconds());
                Api.Reply reply = api.post(
                        "/api/v1/holds",
                        Map.of(
                                "accountId",
                                accounts[account],
                                "amount",
                                step.amount(),
                                "currency",
                                "COP",
                                "description",
                                "Generated hold",
                                "expiresIn",
                                seconds),
                        Keys.fresh());
                if (step.amount() > model.available(account)) {
                    assertThat(reply.status()).as(step + " → " + reply.text()).isEqualTo(422);
                    assertThat(reply.problem()).isEqualTo("insufficient-available-funds");
                    return true;
                }
                reply.expect(201);
                model.held[account] += step.amount();
                model.holds.add(new Hold(
                        reply.id(), account, step.amount(), model.now.plusSeconds(seconds), new String[] {"active"}));
                return false;
            }
            case "capture", "release" -> {
                if (model.holds.isEmpty()) {
                    return false;
                }
                Hold hold = model.holds.get(step.pick() % model.holds.size());
                int destination = step.to() == hold.account() ? (hold.account() % WALLETS) + 1 : step.to();
                if (destination == hold.account()) {
                    destination = 0;
                }
                long amount = 1 + step.amount() % hold.amount();
                boolean capture = step.kind().equals("capture");
                Api.Reply reply = capture
                        ? api.post(
                                "/api/v1/holds/" + hold.id() + "/capture",
                                Map.of(
                                        "amount",
                                        amount,
                                        "destinations",
                                        List.of(Map.of("accountId", accounts[destination], "amount", amount))),
                                Keys.fresh())
                        : api.post("/api/v1/holds/" + hold.id() + "/release", null);
                boolean active = hold.status()[0].equals("active");
                boolean due = !model.now.isBefore(hold.expiresAt());
                if (!capture && hold.status()[0].equals("released")) {
                    // Releasing a released hold answers it as it is: a release is idempotent (HoldingService).
                    reply.expect(200);
                    assertThat(reply.string("/status")).isEqualTo("released");
                    return false;
                }
                if (!active || (capture && due)) {
                    assertThat(reply.status())
                            .as(step + " on a hold " + hold.status()[0] + (due ? ", due" : "") + " → " + reply.text())
                            .isEqualTo(409);
                    assertThat(reply.problem()).isIn("hold-not-active", "hold-expired");
                    return true;
                }
                reply.expect(200);
                model.held[hold.account()] -= hold.amount();
                if (capture) {
                    model.post(hold.account(), "debit", amount);
                    model.post(destination, "credit", amount);
                    hold.status()[0] = "captured";
                } else {
                    hold.status()[0] = "released";
                }
                return false;
            }
            case "reverse", "reverse-again" -> {
                if (model.entries.isEmpty()) {
                    return false;
                }
                Entry entry = model.entries.get(step.pick() % model.entries.size());
                Api.Reply reply = api.post(
                        "/api/v1/entries/" + entry.id() + "/reverse",
                        Map.of("description", "Generated reversal"),
                        Keys.fresh());
                if (entry.reversal()) {
                    assertThat(reply.status()).as(step + " → " + reply.text()).isEqualTo(409);
                    assertThat(reply.problem()).isEqualTo("reversal-not-reversible");
                    return true;
                }
                if (entry.reversed()[0]) {
                    assertThat(reply.status()).as(step + " → " + reply.text()).isEqualTo(409);
                    assertThat(reply.problem()).isEqualTo("entry-already-reversed");
                    return true;
                }
                List<Object[]> mirrored = new ArrayList<>();
                for (Object[] line : entry.lines()) {
                    mirrored.add(new Object[] {line[0], line[1].equals("debit") ? "credit" : "debit", line[2]});
                }
                if (overdraws(model, mirrored)) {
                    assertThat(reply.status()).as(step + " → " + reply.text()).isEqualTo(422);
                    assertThat(reply.problem()).isEqualTo("insufficient-funds");
                    return true;
                }
                reply.expect(201);
                for (Object[] line : mirrored) {
                    model.post((int) line[0], (String) line[1], (long) line[2]);
                }
                entry.reversed()[0] = true;
                model.entries.add(new Entry(reply.id(), mirrored, true, new boolean[1]));
                return false;
            }
            case "time" -> {
                TestApplication.CLOCK.advance(Duration.ofSeconds(step.seconds()));
                model.now = TestApplication.CLOCK.instant();
                Jobs.expireHolds();
                for (Hold hold : model.holds) {
                    if (hold.status()[0].equals("active") && !model.now.isBefore(hold.expiresAt())) {
                        hold.status()[0] = "expired";
                        model.held[hold.account()] -= hold.amount();
                    }
                }
                return false;
            }
            default -> throw new IllegalStateException(step.kind());
        }
    }

    /** The problem the model expects for an entry, or null when it should be recorded. */
    private static String expectedEntry(Model model, List<Object[]> lines, String kind) {
        if (kind.equals("zero")) {
            return "amount-out-of-range";
        }
        if (kind.equals("unbalanced")) {
            return "entry-unbalanced";
        }
        return overdraws(model, lines) ? "insufficient-funds" : null;
    }

    private static boolean overdraws(Model model, List<Object[]> lines) {
        Map<Integer, Long> change = new HashMap<>();
        for (Object[] line : lines) {
            int account = (int) line[0];
            long amount = (long) line[2];
            change.merge(account, model.lowers(account, (String) line[1]) ? -amount : amount, Long::sum);
        }
        for (Map.Entry<Integer, Long> account : change.entrySet()) {
            if (model.constrained(account.getKey()) && model.available(account.getKey()) + account.getValue() < 0) {
                return true;
            }
        }
        return false;
    }

    private static void compare(Api api, UUID[] accounts, Model model, int number, Step step) {
        Map<UUID, long[]> seen = new LinkedHashMap<>();
        for (int index = 0; index <= WALLETS; index++) {
            JsonNode balance =
                    api.get("/api/v1/accounts/" + accounts[index]).expect(200).at("/balance");
            seen.put(accounts[index], new long[] {
                balance.get("balance").asLong(),
                balance.get("held").asLong(),
                balance.get("available").asLong()
            });
        }
        for (int index = 0; index <= WALLETS; index++) {
            long[] answered = seen.get(accounts[index]);
            long[] expected = {
                model.balance[index],
                model.held[index],
                model.constrained(index) ? model.available(index) : model.balance[index]
            };
            assertThat(answered)
                    .as("account " + index + " after step " + number + " " + step + " (balance, held, available)")
                    .containsExactly(expected);
        }
    }

    private static Map<String, Object> line(UUID account, String side, long amount) {
        return Map.of("accountId", account, "side", side, "amount", amount, "currency", "COP");
    }
}
