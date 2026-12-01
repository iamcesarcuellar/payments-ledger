package com.iamcesarcuellar.ledger.tests.properties;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.payments.KeyType;
import com.iamcesarcuellar.ledger.payments.StatusReason;
import com.iamcesarcuellar.ledger.simulator.bank.BankMessages;
import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Invariants;
import com.iamcesarcuellar.ledger.testing.Jobs;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.Property;
import com.iamcesarcuellar.ledger.testing.Scenario;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestBank;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import com.iamcesarcuellar.ledger.testing.TestRail;
import com.iamcesarcuellar.ledger.testing.TestRailDesk;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The operations that move money, for any mixture of incoming payments (accepted, rejected, failed, returned whole),
 * refunds (partial, of the rest, or more than is left) and payouts (paid, rejected, paid and returned, cancelled): what is
 * refunded never passes what was paid; a refund of more than is left is refused; every operation ends in a final state
 * with the entries of that state; no answer is a server error; and every invariant holds at the end.
 */
@Tag("properties")
class MoneyOperationsPropertyTest {

    record Step(String kind, String fate, long amount, int pick) {
        @Override
        public String toString() {
            return kind + "(" + fate + ", " + amount + ", pick " + pick + ")";
        }
    }

    @Test
    void refundsNeverPassWhatWasPaidAndEveryOperationEndsWithItsEntries() {
        Property.of("mixtures of money operations", MoneyOperationsPropertyTest::mixture)
                .cases(6, 40)
                .check(MoneyOperationsPropertyTest::run);
    }

    private static List<Step> mixture(SplittableRandom random) {
        List<Step> steps = new ArrayList<>();
        int length = 8 + random.nextInt(10);
        for (int index = 0; index < length; index++) {
            int choice = random.nextInt(100);
            String kind = choice < 40 ? "pay" : choice < 60 ? "refund" : choice < 72 ? "return" : "payout";
            String fate = switch (kind) {
                case "pay" -> Property.pick(random, List.of("settle", "settle", "settle", "fail", "unknown-key"));
                case "refund" -> Property.pick(random, List.of("partial", "rest", "over", "rejected"));
                case "return" -> Property.pick(random, List.of("settle", "settle", "reject"));
                default ->
                    Property.pick(random, List.of("pay", "pay", "reject", "pay-and-return", "cancel", "too-small"));
            };
            steps.add(new Step(kind, fate, Property.between(random, 1L, 2_000_000L), random.nextInt(1000)));
        }
        return steps;
    }

    private static void run(List<Step> steps) {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet merchant = organization.wallet("merchant");
        api.put("/api/v1/wallets/" + merchant.id() + "/holder/document", Map.of("type", "nit", "number", "999000222-3"))
                .expect(200);
        organization.fund(merchant, 1_000_000L);
        String key = Scenario.mobileKey(api, merchant);
        String participant = TestApplication.bean(TestRail.class).participantOf(organization.id);
        UUID destination = api.post(
                        "/api/v1/wallets/" + merchant.id() + "/payout-destinations",
                        Map.of("bankCode", "9001", "accountType", "savings", "accountNumber", "1234567890"),
                        Keys.fresh())
                .expect(201)
                .id();
        List<UUID> payments = new ArrayList<>();
        Map<UUID, Long> refundedSoFar = new HashMap<>();
        Map<UUID, String> rejected = new HashMap<>();
        List<UUID> toReturn = new ArrayList<>();
        int number = 0;
        for (Step step : steps) {
            number++;
            String where = "step " + number + " " + step;
            switch (step.kind()) {
                case "pay" -> {
                    TestRailDesk.Transfer transfer = TestRailDesk.order(KeyType.MOBILE, key, step.amount());
                    if (step.fate().equals("unknown-key")) {
                        transfer = new TestRailDesk.Transfer(
                                transfer.participantId(),
                                transfer.transactionId(),
                                transfer.messageId(),
                                transfer.endToEndId(),
                                transfer.amount(),
                                transfer.acceptedAt(),
                                KeyType.MOBILE,
                                "3999999999",
                                transfer.creditorAccount(),
                                transfer.creditorName(),
                                transfer.reference());
                        String decision = TestRailDesk.decision(
                                TestRailDesk.deliver(transfer).expect(200));
                        assertThat(decision).as(where).isEqualTo("RJCT AC03");
                        continue;
                    }
                    assertThat(TestRailDesk.decision(
                                    TestRailDesk.deliver(transfer).expect(200)))
                            .as(where)
                            .isEqualTo("ACCP");
                    if (step.fate().equals("settle")) {
                        TestRailDesk.settle(transfer).expect(204);
                    } else {
                        TestRailDesk.reject(transfer, StatusReason.MS03).expect(204);
                    }
                    payments.add(Scenario.paymentOf(api, transfer));
                }
                case "refund" -> {
                    if (payments.isEmpty()) {
                        continue;
                    }
                    UUID payment = payments.get(step.pick() % payments.size());
                    Api.Reply detail = api.get("/api/v1/payments/" + payment).expect(200);
                    long left = detail.number("/amount")
                            - detail.number("/refundedAmount")
                            - detail.number("/refundPendingAmount");
                    assertThat(left)
                            .as(where + ": what is left to refund")
                            .isLessThanOrEqualTo(detail.number("/amount") - refundedSoFar.getOrDefault(payment, 0L));
                    long asked = switch (step.fate()) {
                        case "rest" -> Math.max(1, left);
                        case "over" -> left + 1 + step.amount() % 1000;
                        default -> 1 + step.amount() % Math.max(1, left);
                    };
                    if (step.fate().equals("rejected")) {
                        TestApplication.bean(TestRail.class).nextReturns(participant, TestRail.Script.REJECT);
                    }
                    Api.Reply refund = api.post(
                            "/api/v1/payments/" + payment + "/refunds",
                            Map.of("amount", asked, "reason", "goods_returned"),
                            Keys.fresh());
                    assertThat(refund.status())
                            .as(where + " → " + refund.text())
                            .isLessThan(500);
                    if (asked > left) {
                        assertThat(refund.status())
                                .as(where + ": more than is left was refunded → " + refund.text())
                                .isGreaterThanOrEqualTo(400);
                    }
                    if (refund.status() == 201 && !"rejected".equals(refund.string("/status"))) {
                        refundedSoFar.merge(payment, asked, Long::sum);
                    }
                }
                case "return" -> {
                    if (payments.isEmpty()) {
                        continue;
                    }
                    UUID payment = payments.get(step.pick() % payments.size());
                    if (step.fate().equals("reject")) {
                        TestApplication.bean(TestRail.class).nextReturns(participant, TestRail.Script.REJECT);
                    }
                    Api.Reply returned = api.post(
                            "/api/v1/payments/" + payment + "/return",
                            Map.of("reason", "requested_by_holder"),
                            Keys.fresh());
                    assertThat(returned.status())
                            .as(where + " → " + returned.text())
                            .isLessThan(500);
                    if (returned.status() == 200 && "completed".equals(returned.string("/latestReturn/status"))) {
                        refundedSoFar.put(payment, 0L);
                    }
                }
                default -> {
                    long amount = step.fate().equals("too-small") ? 99_999L : 100_000L + step.amount() % 2_000_000L;
                    Api.Reply payout = api.post(
                            "/api/v1/payouts",
                            Map.of("walletId", merchant.id(), "destinationId", destination, "amount", amount),
                            Keys.fresh());
                    assertThat(payout.status())
                            .as(where + " → " + payout.text())
                            .isLessThan(500);
                    if (step.fate().equals("too-small")) {
                        assertThat(payout.problem()).as(where).isEqualTo("payout-amount-out-of-range");
                    }
                    if (payout.status() != 201) {
                        continue;
                    }
                    switch (step.fate()) {
                        case "cancel" ->
                            api.post("/api/v1/payouts/" + payout.id() + "/cancel", null)
                                    .expect(200);
                        case "reject" -> rejected.put(payout.id(), "AC01");
                        case "pay-and-return" -> toReturn.add(payout.id());
                        default -> {}
                    }
                }
            }
        }
        api.post("/api/v1/payouts/batches", null);
        Jobs.exchangeWithTheBank();
        TestBank bank = TestApplication.bean(TestBank.class);
        bank.close(participant, rejected);
        Jobs.exchangeWithTheBank();
        List<BankMessages.Returned> returns = new ArrayList<>();
        for (UUID payout : toReturn) {
            bank.transactionOf(participant, payout)
                    .ifPresent(transaction -> returns.add(new BankMessages.Returned(
                            transaction.instructionId(), transaction.endToEndId(), transaction.amount(), "AC04")));
        }
        if (!returns.isEmpty()) {
            bank.returnPaid(participant, returns);
            Jobs.exchangeWithTheBank();
        }
        Jobs.resolvePendingRefunds();
        Jobs.resolvePendingReturns();
        assertFinal(organization.id);
        Invariants.hold(organization.id);
    }

    /** Every operation of the organization in a final state with its entries, and no payment refunded beyond itself. */
    private static void assertFinal(UUID organizationId) {
        var jdbc = TestApplication.jdbc();
        List<String> overRefunded =
                jdbc.sql("""
                        SELECT p.id::text FROM payments.incoming_payments p
                        WHERE p.organization_id = :org AND p.amount < (SELECT coalesce(sum(r.amount), 0)
                            FROM payments.payment_refunds r WHERE r.payment_id = p.id AND r.status IN ('pending', 'completed'))""").param("org", organizationId).query(String.class).list();
        assertThat(overRefunded).as("payments refunded beyond their amount").isEmpty();
        List<String> unfinished =
                jdbc.sql("""
                        SELECT 'payment ' || id || ' ' || status FROM payments.incoming_payments
                        WHERE organization_id = :org AND status IN ('received', 'accepted')
                        UNION ALL SELECT 'refund ' || id || ' ' || status FROM payments.payment_refunds
                        WHERE organization_id = :org AND status = 'pending'
                        UNION ALL SELECT 'return ' || id || ' ' || status FROM payments.payment_returns
                        WHERE organization_id = :org AND status = 'pending'
                        UNION ALL SELECT 'payout ' || id || ' ' || status FROM payouts.payouts
                        WHERE organization_id = :org AND status IN ('requested', 'batched', 'sent')""").param("org", organizationId).query(String.class).list();
        assertThat(unfinished).as("operations not in a final state").isEmpty();
        List<String> withoutEntries =
                jdbc.sql("""
                        SELECT 'payment ' || id FROM payments.incoming_payments
                        WHERE organization_id = :org AND status IN ('completed', 'unapplied', 'returned') AND entry_id IS NULL
                        UNION ALL SELECT 'refund ' || id FROM payments.payment_refunds
                        WHERE organization_id = :org AND status = 'completed' AND entry_id IS NULL
                        UNION ALL SELECT 'payout ' || id FROM payouts.payouts WHERE organization_id = :org AND (
                            (status IN ('paid', 'returned') AND settlement_entry_id IS NULL)
                            OR (status = 'rejected' AND rejection_entry_id IS NULL)
                            OR (status = 'returned' AND return_entry_id IS NULL)
                            OR (status = 'cancelled' AND cancellation_entry_id IS NULL))""").param("org", organizationId).query(String.class).list();
        assertThat(withoutEntries)
                .as("operations in a final state without the entries of that state")
                .isEmpty();
    }
}
