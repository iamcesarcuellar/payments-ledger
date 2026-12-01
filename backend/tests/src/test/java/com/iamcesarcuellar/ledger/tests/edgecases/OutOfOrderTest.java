package com.iamcesarcuellar.ledger.tests.edgecases;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.payments.KeyType;
import com.iamcesarcuellar.ledger.simulator.bank.BankMessages;
import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Invariants;
import com.iamcesarcuellar.ledger.testing.Jobs;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.Scenario;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestBank;
import com.iamcesarcuellar.ledger.testing.TestEvents;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import com.iamcesarcuellar.ledger.testing.TestRail;
import com.iamcesarcuellar.ledger.testing.TestRailDesk;
import com.iamcesarcuellar.ledger.worker.events.TestConsumers;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * What arrives repeated, late or out of order, each with one effect, and nothing that cannot be applied yet is lost: the
 * rail's word on a payment before the payment, the payment delivered twice, a return asked before the payment settled;
 * the bank's report of a batch it answered already, a report of part of a batch, and the return of a payout before the
 * report that paid it; and the same event handed twice to each consumer.
 */
@Tag("edge-cases")
class OutOfOrderTest {

    @Test
    void theRailsWordBeforeThePaymentIsRefusedAndThePaymentStillEndsWithTheRailsAnswer() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        String key = Scenario.mobileKey(api, wallet);
        TestRailDesk.Transfer transfer = TestRailDesk.order(KeyType.MOBILE, key, 66_000);
        TestApplication.bean(TestRail.class);
        Api.Reply early = TestRailDesk.notice(transfer, "ACSC", null);
        assertThat(early.status())
                .as("a notice of a payment the ledger never saw → " + early.text())
                .isEqualTo(409);
        assertThat(early.problem()).isEqualTo("rail-message-rejected");
        TestRailDesk.deliver(transfer).expect(200);
        TestRailDesk.settleSilently(transfer);
        TestApplication.CLOCK.advance(Duration.ofMinutes(1));
        Jobs.resolveAwaitingPayments();
        UUID payment = Scenario.paymentOf(api, transfer);
        assertThat(api.get("/api/v1/payments/" + payment).expect(200).string("/status"))
                .as("the worker asked the rail")
                .isEqualTo("completed");
        Invariants.hold(organization.id);
    }

    @Test
    void aPaymentDeliveredTwiceIsOnePaymentWithTheSameAnswer() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        String key = Scenario.mobileKey(api, wallet);
        TestRailDesk.Transfer transfer = TestRailDesk.order(KeyType.MOBILE, key, 31_000);
        String first = TestRailDesk.decision(TestRailDesk.deliver(transfer).expect(200));
        String second = TestRailDesk.decision(TestRailDesk.deliver(transfer).expect(200));
        assertThat(second).isEqualTo(first).isEqualTo("ACCP");
        TestRailDesk.settle(transfer).expect(204);
        assertThat(TestApplication.jdbc()
                        .sql("""
                        SELECT count(*) FROM payments.incoming_payments WHERE rail_transaction_id = :tx""")
                        .param("tx", transfer.transactionId())
                        .query(Long.class)
                        .single())
                .isEqualTo(1);
        String other = TestRailDesk.decision(
                TestRailDesk.deliver(transfer.withAmount(31_001)).expect(200));
        assertThat(other).as("the same identifier with other content").isEqualTo("RJCT AM05");
        Invariants.hold(organization.id);
    }

    @Test
    void aReturnAskedBeforeThePaymentSettledIsRefusedAndAllowedOnceItSettled() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        String key = Scenario.mobileKey(api, wallet);
        TestRailDesk.Transfer transfer = TestRailDesk.order(KeyType.MOBILE, key, 54_000);
        TestRailDesk.deliver(transfer).expect(200);
        UUID payment = Scenario.paymentOf(api, transfer);
        Api.Reply early = api.post(
                "/api/v1/payments/" + payment + "/return", Map.of("reason", "requested_by_holder"), Keys.fresh());
        assertThat(early.status()).as(early.text()).isEqualTo(409);
        assertThat(early.problem()).isEqualTo("payment-not-returnable");
        TestRailDesk.settle(transfer).expect(204);
        api.post("/api/v1/payments/" + payment + "/return", Map.of("reason", "requested_by_holder"), Keys.fresh())
                .expect(200);
        assertThat(api.get("/api/v1/payments/" + payment).expect(200).string("/status"))
                .isEqualTo("returned");
        Invariants.hold(organization.id);
    }

    @Test
    void theBanksRepeatedReportPartialReportAndEarlyReturnEachHaveOneEffect() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("merchant");
        api.put("/api/v1/wallets/" + wallet.id() + "/holder/document", Map.of("type", "nit", "number", "999000222-3"))
                .expect(200);
        organization.fund(wallet, 9_000_000);
        Scenario.mobileKey(api, wallet);
        String participant = TestApplication.bean(TestRail.class).participantOf(organization.id);
        UUID destination = api.post(
                        "/api/v1/wallets/" + wallet.id() + "/payout-destinations",
                        Map.of("bankCode", "9001", "accountType", "savings", "accountNumber", "1234567890"),
                        Keys.fresh())
                .expect(201)
                .id();
        UUID first = payout(api, wallet, destination, 210_000);
        UUID second = payout(api, wallet, destination, 220_000);
        api.post("/api/v1/payouts/batches", null).expect(201);
        Jobs.exchangeWithTheBank();
        TestBank bank = TestApplication.bean(TestBank.class);
        TestBank.Uploaded batch = bank.uploadsOf(participant).getFirst();
        // The return of what the bank will pay, before the report that pays it: it waits, it is not lost.
        BankMessages.Transaction early = bank.transactionOf(participant, second).orElseThrow();
        bank.returnPaid(
                participant,
                List.of(new BankMessages.Returned(early.instructionId(), early.endToEndId(), early.amount(), "MS03")));
        Jobs.exchangeWithTheBank();
        assertThat(status(api, second)).as("its return waits for its payment").isEqualTo("sent");
        bank.report(batch.file().messageId(), Map.of());
        Jobs.exchangeWithTheBank();
        assertThat(status(api, first)).isEqualTo("paid");
        assertThat(status(api, second))
                .as("the waiting return applied after the payment")
                .isEqualTo("returned");
        bank.report(batch.file().messageId(), Map.of(first.toString().replace("-", ""), "AC01"));
        Jobs.exchangeWithTheBank();
        assertThat(status(api, first))
                .as("a report of a batch answered already changes nothing")
                .isEqualTo("paid");
        long settlements = TestApplication.jdbc()
                .sql("""
                        SELECT count(*) FROM ledger.entries WHERE kind = 'payout_settlement' AND origin_id IN (:a, :b)""")
                .param("a", first)
                .param("b", second)
                .query(Long.class)
                .single();
        assertThat(settlements).as("one settlement entry each").isEqualTo(2);
        Invariants.hold(organization.id);
    }

    @Test
    void aReportOfPartOfABatchAppliesWhatItSaysAndTheRestWaitsForItsOwn() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("merchant");
        api.put("/api/v1/wallets/" + wallet.id() + "/holder/document", Map.of("type", "nit", "number", "999000222-3"))
                .expect(200);
        organization.fund(wallet, 9_000_000);
        Scenario.mobileKey(api, wallet);
        String participant = TestApplication.bean(TestRail.class).participantOf(organization.id);
        UUID destination = api.post(
                        "/api/v1/wallets/" + wallet.id() + "/payout-destinations",
                        Map.of("bankCode", "9001", "accountType", "savings", "accountNumber", "1234567890"),
                        Keys.fresh())
                .expect(201)
                .id();
        UUID first = payout(api, wallet, destination, 230_000);
        UUID second = payout(api, wallet, destination, 240_000);
        api.post("/api/v1/payouts/batches", null).expect(201);
        Jobs.exchangeWithTheBank();
        TestBank bank = TestApplication.bean(TestBank.class);
        String batch = bank.uploadsOf(participant).getFirst().file().messageId();
        bank.reportPart(batch, java.util.Set.of(first.toString().replace("-", "")));
        Jobs.exchangeWithTheBank();
        assertThat(status(api, first)).isEqualTo("paid");
        assertThat(status(api, second)).as("not in that report").isEqualTo("sent");
        bank.reportPart(batch, java.util.Set.of(second.toString().replace("-", "")));
        Jobs.exchangeWithTheBank();
        assertThat(status(api, second)).isEqualTo("paid");
        Invariants.hold(organization.id);
    }

    @Test
    void theSameEventHandedTwiceToEachConsumerHasOneEffect() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        String key = Scenario.mobileKey(api, wallet);
        com.iamcesarcuellar.ledger.testing.WebhookReceiver receiver =
                com.iamcesarcuellar.ledger.testing.WebhookReceiver.start();
        try {
            api.post(
                            "/api/v1/webhooks",
                            Map.of(
                                    "url",
                                    receiver.url(),
                                    "description",
                                    "Twice",
                                    "eventTypes",
                                    List.of("payment.completed")),
                            Keys.fresh())
                    .expect(201);
            UUID payment = Scenario.pay(api, key, 47_000);
            TestEvents.publish();
            var jdbc = TestApplication.jdbc();
            List<UUID> events = jdbc.sql("""
                            SELECT event_id FROM common.outbox WHERE organization_id = :org
                            AND event_type IN ('movement.recorded', 'payment.completed')""")
                    .param("org", organization.id)
                    .query(UUID.class)
                    .list();
            long movements = jdbc.sql("SELECT count(*) FROM ledger.movements WHERE organization_id = :org")
                    .param("org", organization.id)
                    .query(Long.class)
                    .single();
            long copies = jdbc.sql("SELECT count(*) FROM reconciliation.ledger_lines WHERE organization_id = :org")
                    .param("org", organization.id)
                    .query(Long.class)
                    .single();
            long deliveries = jdbc.sql("SELECT count(*) FROM webhooks.deliveries WHERE organization_id = :org")
                    .param("org", organization.id)
                    .query(Long.class)
                    .single();
            for (UUID event : events) {
                for (TestConsumers.Outcome outcome : TestEvents.deliverAgain(event)) {
                    assertThat(outcome.outcome())
                            .as(outcome.consumer() + " with an event it applied already")
                            .isIn("DUPLICATE", "IGNORED");
                }
            }
            assertThat(jdbc.sql("SELECT count(*) FROM ledger.movements WHERE organization_id = :org")
                            .param("org", organization.id)
                            .query(Long.class)
                            .single())
                    .isEqualTo(movements);
            assertThat(jdbc.sql("SELECT count(*) FROM reconciliation.ledger_lines WHERE organization_id = :org")
                            .param("org", organization.id)
                            .query(Long.class)
                            .single())
                    .isEqualTo(copies);
            assertThat(jdbc.sql("SELECT count(*) FROM webhooks.deliveries WHERE organization_id = :org")
                            .param("org", organization.id)
                            .query(Long.class)
                            .single())
                    .isEqualTo(deliveries)
                    .isPositive();
            assertThat(payment).isNotNull();
            Invariants.hold(organization.id);
        } finally {
            receiver.stop();
        }
    }

    private static UUID payout(Api api, TestOrg.Wallet wallet, UUID destination, long amount) {
        return api.post(
                        "/api/v1/payouts",
                        Map.of("walletId", wallet.id(), "destinationId", destination, "amount", amount),
                        Keys.fresh())
                .expect(201)
                .id();
    }

    private static String status(Api api, UUID payout) {
        return api.get("/api/v1/payouts/" + payout).expect(200).string("/status");
    }
}
