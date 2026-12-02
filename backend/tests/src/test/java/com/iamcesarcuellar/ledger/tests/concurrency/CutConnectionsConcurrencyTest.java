package com.iamcesarcuellar.ledger.tests.concurrency;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Concurrency;
import com.iamcesarcuellar.ledger.testing.FaultPoint;
import com.iamcesarcuellar.ledger.testing.Invariants;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.Scenario;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import com.iamcesarcuellar.ledger.testing.TestRun;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Connections cut in the middle (ADR 127): writes of every kind (an entry, a hold, its capture, a payout, a refund,
 * a whole return and a wallet), many at once, each with its connection cut by the tests' point of failure at a step drawn
 * at random, then sent again with the same key until it is answered. Nothing is left half done (every invariant holds,
 * and each operation has exactly the rows of its kind), and each operation is done once.
 */
@Tag("concurrency")
class CutConnectionsConcurrencyTest {

    private static final List<String> KINDS =
            List.of("entry", "hold", "capture", "payout", "refund", "return", "wallet");

    record Cut(String kind, String key, Api.Reply answer, UUID target) {}

    @Test
    void aWriteCutAtAnyStepAndSentAgainWithItsKeyIsDoneOnce() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("merchant");
        api.put("/api/v1/wallets/" + wallet.id() + "/holder/document", Map.of("type", "nit", "number", "999000222-3"))
                .expect(200);
        organization.fund(wallet, 9_000_000_000L);
        TestOrg.Wallet other = organization.wallet("customer");
        UUID destination = api.post(
                        "/api/v1/wallets/" + wallet.id() + "/payout-destinations",
                        Map.of("bankCode", "9001", "accountType", "savings", "accountNumber", "1234567890"),
                        Keys.fresh())
                .expect(201)
                .id();
        String key = Scenario.mobileKey(api, wallet);
        int threads = Concurrency.threads(12, 24);
        int operations = TestRun.scaled(84, 420);
        for (int round = 1; round <= Concurrency.rounds(); round++) {
            List<UUID> holds = new ArrayList<>();
            List<UUID> payments = new ArrayList<>();
            for (int index = 0; index < operations; index++) {
                holds.add(api.post(
                                "/api/v1/holds",
                                Map.of(
                                        "accountId",
                                        wallet.accountId(),
                                        "amount",
                                        2_000,
                                        "currency",
                                        "COP",
                                        "description",
                                        "To capture",
                                        "expiresIn",
                                        3600),
                                Keys.fresh())
                        .expect(201)
                        .id());
                payments.add(index % 7 == 4 || index % 7 == 5 ? Scenario.pay(api, key, 300_000L) : null);
            }
            long seed = TestRun.seed() * 13 + round;
            long cutsBefore = FaultPoint.cuts();
            List<Cut> cuts =
                    Concurrency.round("writes cut in the middle and sent again", threads, operations, number -> {
                        SplittableRandom random = new SplittableRandom(seed + number);
                        String kind = KINDS.get(number % KINDS.size());
                        String idempotency = Keys.fresh();
                        UUID target = switch (kind) {
                            case "capture" -> holds.get(number);
                            case "refund", "return" -> payments.get(number);
                            // A wallet's holder is named after the round's own run, so that each round makes new ones.
                            case "wallet" ->
                                UUID.nameUUIDFromBytes((seed + "-" + number).getBytes(StandardCharsets.UTF_8));
                            default -> null;
                        };
                        Api.Reply answer = null;
                        for (int attempt = 0; answer == null; attempt++) {
                            Api.Request request = request(
                                            api,
                                            kind,
                                            number,
                                            wallet,
                                            other,
                                            destination,
                                            target,
                                            organization.account("payout_bank"))
                                    .key(idempotency);
                            if (attempt == 0) {
                                request.cutAtStep(1 + random.nextInt(25));
                            }
                            Api.Reply reply = request.send();
                            if (reply.status() >= 500 && attempt == 0) {
                                continue;
                            }
                            answer = Concurrency.noServerError(reply, kind + " " + number);
                        }
                        assertThat(answer.status())
                                .as(kind + " " + number + " → " + answer.text())
                                .isIn(200, 201);
                        Api.Reply again = request(
                                        api,
                                        kind,
                                        number,
                                        wallet,
                                        other,
                                        destination,
                                        target,
                                        organization.account("payout_bank"))
                                .key(idempotency)
                                .send();
                        assertThat(again.bytes())
                                .as(kind + " sent once more with its key answers the same")
                                .isEqualTo(answer.bytes());
                        return new Cut(kind, idempotency, answer, target);
                    });
            assertThat(FaultPoint.cuts() - cutsBefore)
                    .as("connections cut in round " + round)
                    .isPositive();
            var jdbc = TestApplication.jdbc();
            for (Cut cut : cuts) {
                switch (cut.kind()) {
                    case "capture" ->
                        assertThat(jdbc.sql("""
                                    SELECT count(*) FROM ledger.entries WHERE kind = 'hold_capture' AND origin_id = :hold""")
                                        .param("hold", cut.target())
                                        .query(Long.class)
                                        .single())
                                .as("one capture")
                                .isEqualTo(1);
                    case "refund" ->
                        assertThat(jdbc.sql("SELECT count(*) FROM payments.payment_refunds WHERE payment_id = :p")
                                        .param("p", cut.target())
                                        .query(Long.class)
                                        .single())
                                .as("one refund")
                                .isEqualTo(1);
                    case "return" ->
                        assertThat(jdbc.sql("SELECT count(*) FROM payments.payment_returns WHERE payment_id = :p")
                                        .param("p", cut.target())
                                        .query(Long.class)
                                        .single())
                                .as("one return")
                                .isEqualTo(1);
                    case "payout" ->
                        assertThat(jdbc.sql("""
                                    SELECT count(*) FROM payouts.payouts WHERE id = :id AND request_entry_id IS NOT NULL""")
                                        .param("id", cut.answer().id())
                                        .query(Long.class)
                                        .single())
                                .as("the payout with its entry")
                                .isEqualTo(1);
                    default -> {}
                }
            }
            assertThat(jdbc.sql(
                                    "SELECT count(*) FROM common.idempotency_keys WHERE scope_id = :org AND status_code IS NULL")
                            .param("org", organization.id)
                            .query(Long.class)
                            .single())
                    .as("keys kept without their answer")
                    .isZero();
            Invariants.hold(organization.id);
        }
    }

    private static Api.Request request(
            Api api,
            String kind,
            int number,
            TestOrg.Wallet wallet,
            TestOrg.Wallet other,
            UUID destination,
            UUID target,
            UUID bank) {
        return switch (kind) {
            case "entry" ->
                api.request("POST", "/api/v1/entries")
                        .body(TestOrg.entryBody("Cut " + number, bank, other.accountId(), 1_000 + number));
            case "hold" ->
                api.request("POST", "/api/v1/holds")
                        .body(Map.of(
                                "accountId",
                                wallet.accountId(),
                                "amount",
                                1_000 + number,
                                "currency",
                                "COP",
                                "description",
                                "Cut " + number,
                                "expiresIn",
                                3600));
            case "capture" ->
                api.request("POST", "/api/v1/holds/" + target + "/capture")
                        .body(Map.of(
                                "amount",
                                1_500,
                                "destinations",
                                List.of(Map.of("accountId", other.accountId(), "amount", 1_500))));
            case "payout" ->
                api.request("POST", "/api/v1/payouts")
                        .body(Map.of(
                                "walletId", wallet.id(), "destinationId", destination, "amount", 100_000 + number));
            case "refund" ->
                api.request("POST", "/api/v1/payments/" + target + "/refunds")
                        .body(Map.of("amount", 10_000 + number, "reason", "goods_returned"));
            case "return" ->
                api.request("POST", "/api/v1/payments/" + target + "/return")
                        .body(Map.of("reason", "requested_by_holder"));
            default ->
                api.request("POST", "/api/v1/wallets")
                        .body(Map.of(
                                "holder",
                                Map.of(
                                        "kind",
                                        "customer",
                                        "externalReference",
                                        "CUT-" + number + "-" + target,
                                        "name",
                                        "Synthetic holder"),
                                "currency",
                                "COP"));
        };
    }
}
