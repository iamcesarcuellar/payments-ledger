package com.iamcesarcuellar.ledger.tests.edgecases;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.payouts.internal.BankExchange;
import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Invariants;
import com.iamcesarcuellar.ledger.testing.Jobs;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.Scenario;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestBank;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import com.iamcesarcuellar.ledger.testing.TestRail;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * The worker's jobs take what waits one item at a time (ADR 138): a batch the bank keeps refusing, a batch whose sending
 * fails with an error of the worker's own, an organization whose outbox cannot be read and a key whose settling fails
 * are each left for the next run, and the items after them go on in this one. The bank's tests first let the exchange
 * try what earlier tests left waiting, so that the batches they watch are the only ones never tried.
 */
@Tag("edge-cases")
class OneAtATimeTest {

    @Test
    void aBatchTheBankKeepsRefusingDoesNotHoldBackANewerOne() {
        Payer refused = Payer.create();
        Payer newer = Payer.create();
        Jobs.exchangeWithTheBank();
        TestBank bank = TestApplication.bean(TestBank.class);
        bank.nextUploads(refused.participant, TestBank.Script.REFUSE, TestBank.Script.REFUSE);
        UUID refusedBatch = refused.cut();
        TestApplication.CLOCK.advance(Duration.ofSeconds(1));
        newer.cut();
        BankExchange exchange = TestApplication.bean(BankExchange.class);
        exchange.send(1);
        assertThat(refused.batch(refusedBatch).number("/batch/sendAttempts"))
                .as("the older batch was tried first")
                .isEqualTo(1);
        exchange.send(1);
        assertThat(newer.payoutStatus())
                .as("a batch never tried goes before one the bank refused")
                .isEqualTo("sent");
        Jobs.exchangeWithTheBank();
        assertThat(refused.payoutStatus()).as("refused a second time").isEqualTo("batched");
        Jobs.exchangeWithTheBank();
        assertThat(refused.payoutStatus()).as("taken the third time").isEqualTo("sent");
        assertThat(bank.uploadsOf(refused.participant)).hasSize(1);
        Invariants.hold(refused.organization.id);
        Invariants.hold(newer.organization.id);
    }

    @Test
    void aBatchWhoseSendingFailsDoesNotStopTheBatchesAfterIt() {
        Payer failing = Payer.create();
        Payer next = Payer.create();
        Jobs.exchangeWithTheBank();
        TestBank bank = TestApplication.bean(TestBank.class);
        bank.nextUploads(failing.participant, TestBank.Script.FAIL);
        UUID failingBatch = failing.cut();
        TestApplication.CLOCK.advance(Duration.ofSeconds(1));
        next.cut();
        Jobs.exchangeWithTheBank();
        assertThat(next.payoutStatus()).as("sent in the same exchange").isEqualTo("sent");
        Api.Reply batch = failing.batch(failingBatch);
        assertThat(batch.string("/batch/status")).isEqualTo("closed");
        assertThat(batch.number("/batch/sendAttempts")).isEqualTo(1);
        assertThat(batch.string("/batch/lastError")).isEqualTo("failed: the worker could not send the file");
        Jobs.exchangeWithTheBank();
        assertThat(failing.payoutStatus()).as("sent by the next exchange").isEqualTo("sent");
        assertThat(bank.uploadsOf(failing.participant)).hasSize(1);
        Invariants.hold(failing.organization.id);
        Invariants.hold(next.organization.id);
    }

    @Test
    void anOutboxThatCannotBeReadDoesNotStopTheOrganizationsAfterIt() {
        Payer one = Payer.create();
        Payer other = Payer.create();
        one.cut();
        other.cut();
        Jobs.exchangeWithTheBank();
        assertThat(one.payoutStatus()).isEqualTo("sent");
        assertThat(other.payoutStatus()).isEqualTo("sent");
        TestBank bank = TestApplication.bean(TestBank.class);
        bank.close(one.participant, Map.of());
        bank.close(other.participant, Map.of());
        Payer failing = readFirst(one, other);
        Payer after = failing == one ? other : one;
        bank.nextReads(failing.participant, TestBank.Script.FAIL);
        Jobs.exchangeWithTheBank();
        assertThat(after.payoutStatus())
                .as("its report taken and applied in the same exchange")
                .isEqualTo("paid");
        assertThat(failing.payoutStatus()).isEqualTo("sent");
        Jobs.exchangeWithTheBank();
        assertThat(failing.payoutStatus())
                .as("its report taken by the next exchange")
                .isEqualTo("paid");
        Invariants.hold(one.organization.id);
        Invariants.hold(other.organization.id);
    }

    @Test
    void aKeyWhoseSettlingFailsDoesNotStopTheKeysAfterIt() {
        PendingKey failing = PendingKey.create();
        PendingKey next = PendingKey.create();
        TestApplication.CLOCK.advance(Duration.ofMinutes(3));
        TestApplication.bean(TestRail.class).nextKeys(failing.participant, TestRail.Script.FAIL);
        Jobs.settleUnfinishedKeys();
        assertThat(next.status()).as("refused in the same run").isEqualTo("refused");
        assertThat(failing.status()).isEqualTo("pending");
        Jobs.settleUnfinishedKeys();
        assertThat(failing.status()).as("refused by the next run").isEqualTo("refused");
    }

    /** The one of the two whose bank cursor is read first: in order of organization, as the database orders uuids. */
    private static Payer readFirst(Payer a, Payer b) {
        UUID x = a.organization.id;
        UUID y = b.organization.id;
        int order = Long.compareUnsigned(x.getMostSignificantBits(), y.getMostSignificantBits());
        if (order == 0) {
            order = Long.compareUnsigned(x.getLeastSignificantBits(), y.getLeastSignificantBits());
        }
        return order < 0 ? a : b;
    }

    /** An organization with a merchant wallet, enrolled at the rail, whose payout waits for a batch. */
    private static final class Payer {

        final TestOrg organization;
        final Api api;
        final String participant;
        final UUID payout;

        private Payer(TestOrg organization, String participant, UUID payout) {
            this.organization = organization;
            this.api = organization.api();
            this.participant = participant;
            this.payout = payout;
        }

        static Payer create() {
            TestOrg organization = TestOrg.create();
            Api api = organization.api();
            TestOrg.Wallet wallet = organization.wallet("merchant");
            api.put(
                            "/api/v1/wallets/" + wallet.id() + "/holder/document",
                            Map.of("type", "nit", "number", "999000222-3"))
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
            return new Payer(organization, participant, payout);
        }

        /** Cuts the organization's batch now, with its payout alone. */
        UUID cut() {
            return UUID.fromString(
                    api.post("/api/v1/payouts/batches", null).expect(201).string("/items/0/id"));
        }

        String payoutStatus() {
            return api.get("/api/v1/payouts/" + payout).expect(200).string("/status");
        }

        Api.Reply batch(UUID batchId) {
            return api.get("/api/v1/payouts/batches/" + batchId).expect(200);
        }
    }

    /** A wallet's mobile key whose registration the rail left unanswered: pending until the worker settles it. */
    private static final class PendingKey {

        final Api api;
        final TestOrg.Wallet wallet;
        final String participant;
        final String value;

        private PendingKey(Api api, TestOrg.Wallet wallet, String participant, String value) {
            this.api = api;
            this.wallet = wallet;
            this.participant = participant;
            this.value = value;
        }

        static PendingKey create() {
            TestOrg organization = TestOrg.create();
            Api api = organization.api();
            TestOrg.Wallet wallet = organization.wallet("customer");
            Scenario.mobileKey(api, wallet);
            TestRail rail = TestApplication.bean(TestRail.class);
            String participant = rail.participantOf(organization.id);
            String value = "3"
                    + String.format(
                            Locale.ROOT,
                            "%09d",
                            Math.floorMod(UUID.randomUUID().getLeastSignificantBits(), 1_000_000_000L));
            rail.nextKeys(participant, TestRail.Script.NO_ANSWER, TestRail.Script.NO_ANSWER);
            Api.Reply refused = api.post(
                    "/api/v1/wallets/" + wallet.id() + "/payment-keys",
                    Map.of("type", "mobile", "value", value),
                    Keys.fresh());
            assertThat(refused.status()).as(refused.text()).isEqualTo(503);
            assertThat(refused.problem()).as(refused.text()).isEqualTo("rail-unavailable");
            PendingKey key = new PendingKey(api, wallet, participant, value);
            assertThat(key.status()).isEqualTo("pending");
            return key;
        }

        String status() {
            for (JsonNode key : api.get("/api/v1/wallets/" + wallet.id() + "/payment-keys")
                    .expect(200)
                    .at("/items")) {
                if (value.equals(key.path("value").asString(null))) {
                    return key.get("status").asString();
                }
            }
            throw new AssertionError("The wallet has no key " + value);
        }
    }
}
