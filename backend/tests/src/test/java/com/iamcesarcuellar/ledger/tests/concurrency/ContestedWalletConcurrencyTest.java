package com.iamcesarcuellar.ledger.tests.concurrency;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.payments.KeyType;
import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Concurrency;
import com.iamcesarcuellar.ledger.testing.Invariants;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.Scenario;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import com.iamcesarcuellar.ledger.testing.TestRailDesk;
import com.iamcesarcuellar.ledger.testing.TestRun;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A contested wallet with just enough money: incoming payments, refunds, payouts and holds on it at once. The
 * available balance never goes below zero, the balance is what the operations that were done say, and what was refused
 * leaves no trace: no payout, refund, hold or entry beyond the ones answered as done.
 */
@Tag("concurrency")
class ContestedWalletConcurrencyTest {

    /** One operation and how it ended: its kind, its amount and whether it was done. */
    record Done(String kind, long amount, boolean done) {}

    @Test
    void paymentsRefundsPayoutsAndHoldsAtOnceNeverOverdrawTheWallet() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("merchant");
        api.put("/api/v1/wallets/" + wallet.id() + "/holder/document", Map.of("type", "nit", "number", "999000222-3"))
                .expect(200);
        String key = Scenario.mobileKey(api, wallet);
        UUID destination = api.post(
                        "/api/v1/wallets/" + wallet.id() + "/payout-destinations",
                        Map.of("bankCode", "9001", "accountType", "savings", "accountNumber", "1234567890"),
                        Keys.fresh())
                .expect(201)
                .id();
        List<UUID> paid = new ArrayList<>();
        for (int index = 0; index < 6; index++) {
            paid.add(Scenario.pay(api, key, 400_000L));
        }
        int threads = Concurrency.threads(24, 48);
        int operations = TestRun.scaled(240, 1200);
        for (int round = 1; round <= Concurrency.rounds(); round++) {
            long seed = TestRun.seed() * 7 + round;
            Counts before = Counts.of(organization.id);
            long balance = balance(api, wallet);
            List<Done> results = Concurrency.round("a contested wallet", threads, operations, number -> {
                SplittableRandom random = new SplittableRandom(seed + number);
                return switch (random.nextInt(4)) {
                    case 0 -> {
                        long amount = 1_000 + random.nextLong(200_000);
                        TestRailDesk.Transfer transfer = TestRailDesk.order(KeyType.MOBILE, key, amount);
                        boolean accepted = TestRailDesk.decision(
                                        Concurrency.noServerError(TestRailDesk.deliver(transfer), "payment"))
                                .equals("ACCP");
                        Concurrency.noServerError(TestRailDesk.settle(transfer), "settlement");
                        yield new Done("payment", amount, accepted);
                    }
                    case 1 -> {
                        long amount = 1 + random.nextLong(60_000);
                        Api.Reply refund = Concurrency.noServerError(
                                api.post(
                                        "/api/v1/payments/" + paid.get(random.nextInt(paid.size())) + "/refunds",
                                        Map.of("amount", amount, "reason", "goods_returned"),
                                        Keys.fresh()),
                                "refund");
                        yield new Done(
                                "refund",
                                amount,
                                refund.status() == 201 && !"rejected".equals(refund.string("/status")));
                    }
                    case 2 -> {
                        long amount = 100_000 + random.nextLong(400_000);
                        Api.Reply payout = Concurrency.noServerError(
                                api.post(
                                        "/api/v1/payouts",
                                        Map.of("walletId", wallet.id(), "destinationId", destination, "amount", amount),
                                        Keys.fresh()),
                                "payout");
                        yield new Done("payout", amount, payout.status() == 201);
                    }
                    default -> {
                        long amount = 1 + random.nextLong(300_000);
                        Api.Reply hold = Concurrency.noServerError(
                                api.post(
                                        "/api/v1/holds",
                                        Map.of(
                                                "accountId",
                                                wallet.accountId(),
                                                "amount",
                                                amount,
                                                "currency",
                                                "COP",
                                                "description",
                                                "Contested",
                                                "expiresIn",
                                                3600),
                                        Keys.fresh()),
                                "hold");
                        yield new Done("hold", amount, hold.status() == 201);
                    }
                };
            });
            long expected = balance;
            for (Done done : results) {
                if (done.done()) {
                    expected += switch (done.kind()) {
                        case "payment" -> done.amount();
                        case "refund", "payout" -> -done.amount();
                        default -> 0;
                    };
                }
            }
            Api.Reply account =
                    api.get("/api/v1/accounts/" + wallet.accountId()).expect(200);
            assertThat(account.number("/balance/balance"))
                    .as("the wallet's balance after round " + round)
                    .isEqualTo(expected);
            assertThat(account.number("/balance/available"))
                    .as("never below zero")
                    .isNotNegative();
            Counts after = Counts.of(organization.id);
            assertThat(after.payouts() - before.payouts())
                    .as("payouts made")
                    .isEqualTo(results.stream()
                            .filter(done -> done.kind().equals("payout") && done.done())
                            .count());
            assertThat(after.refunds() - before.refunds())
                    .as("refunds made")
                    .isEqualTo(results.stream()
                            .filter(done -> done.kind().equals("refund") && done.done())
                            .count());
            assertThat(after.holds() - before.holds())
                    .as("holds made, the refunds' own among them")
                    .isEqualTo(results.stream()
                            .filter(done ->
                                    (done.kind().equals("hold") || done.kind().equals("refund")) && done.done())
                            .count());
            api.get("/api/v1/holds?accountId=" + wallet.accountId() + "&status=active&limit=200")
                    .expect(200)
                    .at("/items")
                    .forEach(hold -> api.post("/api/v1/holds/" + hold.get("id").asString() + "/release", null));
            Invariants.hold(organization.id);
        }
    }

    private static long balance(Api api, TestOrg.Wallet wallet) {
        return api.get("/api/v1/accounts/" + wallet.accountId()).expect(200).number("/balance/balance");
    }

    record Counts(long payouts, long refunds, long holds) {
        static Counts of(UUID organizationId) {
            return TestApplication.jdbc()
                    .sql("""
                            SELECT (SELECT count(*) FROM payouts.payouts WHERE organization_id = :org) AS payouts,
                                   (SELECT count(*) FROM payments.payment_refunds WHERE organization_id = :org) AS refunds,
                                   (SELECT count(*) FROM ledger.holds WHERE organization_id = :org) AS holds""")
                    .param("org", organizationId)
                    .query((row, number) ->
                            new Counts(row.getLong("payouts"), row.getLong("refunds"), row.getLong("holds")))
                    .single();
        }
    }
}
