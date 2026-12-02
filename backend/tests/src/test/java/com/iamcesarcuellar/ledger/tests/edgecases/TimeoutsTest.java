package com.iamcesarcuellar.ledger.tests.edgecases;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.payments.KeyType;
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
import com.iamcesarcuellar.ledger.testing.WebhookReceiver;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * Waits that run out and are tried again: the rail that does not answer a return, the bank that does not answer an
 * upload, and a webhook destination that does not answer in time; the rail's confirmation that arrives after the ledger
 * stopped waiting for it; and an answer that arrives twice.
 */
@Tag("edge-cases")
class TimeoutsTest {

    @Test
    void aReturnTheRailDidNotAnswerIsAskedAboutAgainAndEndsOnce() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        UUID payment = Scenario.pay(api, Scenario.mobileKey(api, wallet), 90_000);
        TestRail rail = TestApplication.bean(TestRail.class);
        String participant = rail.participantOf(organization.id);
        rail.nextReturns(participant, TestRail.Script.NO_ANSWER);
        api.post("/api/v1/payments/" + payment + "/return", Map.of("reason", "requested_by_holder"), Keys.fresh())
                .expect(200);
        rail.nextStatuses(participant, TestRail.Script.NO_ANSWER);
        Jobs.resolvePendingReturns();
        assertThat(api.get("/api/v1/payments/" + payment).expect(200).string("/latestReturn/status"))
                .as("still pending while the rail is silent")
                .isEqualTo("pending");
        TestApplication.CLOCK.advance(Duration.ofMinutes(1));
        Jobs.resolvePendingReturns();
        Jobs.resolvePendingReturns();
        Api.Reply after = api.get("/api/v1/payments/" + payment).expect(200);
        assertThat(after.string("/status")).isEqualTo("returned");
        assertThat(rail.returnsOf(participant))
                .as("the rail settled the return once")
                .hasSize(1);
        Invariants.hold(organization.id);
    }

    @Test
    void aBatchTheBankDidNotTakeIsSentAgainAndPaidOnce() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("merchant");
        api.put("/api/v1/wallets/" + wallet.id() + "/holder/document", Map.of("type", "nit", "number", "999000222-3"))
                .expect(200);
        organization.fund(wallet, 5_000_000);
        Scenario.mobileKey(api, wallet);
        String participant = TestApplication.bean(TestRail.class).participantOf(organization.id);
        UUID destination = api.post(
                        "/api/v1/wallets/" + wallet.id() + "/payout-destinations",
                        Map.of("bankCode", "9001", "accountType", "savings", "accountNumber", "1234567890"),
                        Keys.fresh())
                .expect(201)
                .id();
        UUID payout = api.post(
                        "/api/v1/payouts",
                        Map.of("walletId", wallet.id(), "destinationId", destination, "amount", 250_000),
                        Keys.fresh())
                .expect(201)
                .id();
        TestBank bank = TestApplication.bean(TestBank.class);
        bank.nextUploads(participant, TestBank.Script.NO_ANSWER, TestBank.Script.NO_ANSWER);
        api.post("/api/v1/payouts/batches", null).expect(201);
        for (int attempt = 0; attempt < 3; attempt++) {
            Jobs.exchangeWithTheBank();
            TestApplication.CLOCK.advance(Duration.ofMinutes(2));
        }
        assertThat(api.get("/api/v1/payouts/" + payout).expect(200).string("/status"))
                .isEqualTo("sent");
        bank.close(participant, Map.of());
        Jobs.exchangeWithTheBank();
        assertThat(api.get("/api/v1/payouts/" + payout).expect(200).string("/status"))
                .isEqualTo("paid");
        assertThat(bank.uploadsOf(participant)).hasSize(1);
        Invariants.hold(organization.id);
    }

    @Test
    void aDestinationThatDoesNotAnswerInTimeIsTriedAgainAndTheDeliveryEndsDelivered() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        String key = Scenario.mobileKey(api, wallet);
        WebhookReceiver receiver = WebhookReceiver.start();
        try {
            UUID webhook = api.post(
                            "/api/v1/webhooks",
                            Map.of(
                                    "url",
                                    receiver.url(),
                                    "description",
                                    "A slow destination",
                                    "eventTypes",
                                    List.of("payment.completed")),
                            Keys.fresh())
                    .expect(201)
                    .id();
            Scenario.pay(api, key, 70_000);
            TestEvents.publish();
            receiver.holdNext(1);
            Jobs.sendWebhooks();
            receiver.release();
            JsonNode first = deliveries(api, webhook).get(0);
            assertThat(first.get("status").asString())
                    .as("after a wait that ran out")
                    .isEqualTo("pending");
            UUID delivery = UUID.fromString(first.get("id").asString());
            JsonNode attempts = api.get("/api/v1/webhooks/" + webhook + "/deliveries/" + delivery)
                    .expect(200)
                    .at("/attempts");
            // A wait that ran out is not told apart from any other way of not reaching the destination (ADR 172).
            assertThat(attempts.get(0).get("outcome").asString()).isEqualTo("unreachable");
            assertThat(attempts.get(0).get("durationMs").isNull()).isTrue();
            assertThat(attempts.get(0).get("error").isNull()).isTrue();
            TestApplication.CLOCK.advance(Duration.ofSeconds(6));
            Jobs.sendWebhooks();
            assertThat(deliveries(api, webhook).get(0).get("status").asString()).isEqualTo("delivered");
            assertThat(receiver.received())
                    .as("the destination got it twice: at least once, idempotent by the event's id")
                    .hasSize(2);
            assertThat(receiver.received().get(0).header("Ledger-Event-Id"))
                    .isEqualTo(receiver.received().get(1).header("Ledger-Event-Id"));
        } finally {
            receiver.stop();
        }
    }

    @Test
    void aConfirmationAfterTheLedgerStoppedWaitingCompletesThePaymentOnceAndASecondCopyChangesNothing() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        String key = Scenario.mobileKey(api, wallet);
        TestRailDesk.Transfer transfer = TestRailDesk.order(KeyType.MOBILE, key, 45_000);
        TestRailDesk.deliver(transfer).expect(200);
        // The worker asks, and the rail has not settled it yet.
        TestApplication.CLOCK.advance(Duration.ofMinutes(1));
        Jobs.resolveAwaitingPayments();
        UUID payment = Scenario.paymentOf(api, transfer);
        assertThat(api.get("/api/v1/payments/" + payment).expect(200).string("/status"))
                .isEqualTo("accepted");
        TestRailDesk.settle(transfer).expect(204);
        Api.Reply twice = TestRailDesk.notice(transfer, "ACSC", null);
        assertThat(twice.status())
                .as("the same confirmation again → " + twice.text())
                .isEqualTo(204);
        Api.Reply detail = api.get("/api/v1/payments/" + payment).expect(200);
        assertThat(detail.string("/status")).isEqualTo("completed");
        assertThat(TestApplication.jdbc()
                        .sql("""
                        SELECT count(*) FROM ledger.entries WHERE kind = 'incoming_payment' AND origin_id = :payment""")
                        .param("payment", payment)
                        .query(Long.class)
                        .single())
                .as("one entry")
                .isEqualTo(1);
        Invariants.hold(organization.id);
    }

    private static JsonNode deliveries(Api api, UUID webhook) {
        return api.get("/api/v1/webhooks/" + webhook + "/deliveries")
                .expect(200)
                .at("/items");
    }
}
