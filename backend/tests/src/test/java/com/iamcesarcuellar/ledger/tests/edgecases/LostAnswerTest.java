package com.iamcesarcuellar.ledger.tests.edgecases;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Footprint;
import com.iamcesarcuellar.ledger.testing.Invariants;
import com.iamcesarcuellar.ledger.testing.Jobs;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.Scenario;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestBank;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import com.iamcesarcuellar.ledger.testing.TestRail;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The answer that is lost. Inward: the server did the write and its answer never reached the client, who sends it again
 * with its key and gets the same answer, with one effect. Outward: the rail settles a return, or the bank keeps a batch's
 * file, and its answer never reaches the ledger; the ledger finds out later and the operation ends once.
 */
@Tag("edge-cases")
class LostAnswerTest {

    @Test
    void theClientThatNeverHeardTheAnswerSendsAgainAndGetsTheSameWithOneEffect() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("merchant");
        api.put("/api/v1/wallets/" + wallet.id() + "/holder/document", Map.of("type", "nit", "number", "999000222-3"))
                .expect(200);
        organization.fund(wallet, 5_000_000);
        UUID destination = api.post(
                        "/api/v1/wallets/" + wallet.id() + "/payout-destinations",
                        Map.of("bankCode", "9001", "accountType", "savings", "accountNumber", "1234567890"),
                        Keys.fresh())
                .expect(201)
                .id();
        String key = Keys.fresh();
        Map<String, Object> body = Map.of("walletId", wallet.id(), "destinationId", destination, "amount", 200_000);
        long payoutsBefore = payouts(organization.id);
        // The first answer is the one lost: the client discards it, as if the connection had dropped after the commit.
        api.post("/api/v1/payouts", body, key).expect(201);
        Api.Reply again = api.post("/api/v1/payouts", body, key).expect(201);
        assertThat(again.replayed()).isTrue();
        assertThat(payouts(organization.id) - payoutsBefore).isEqualTo(1);
        Invariants.hold(organization.id);
    }

    @Test
    void theRailSettlesAReturnAndItsAnswerIsLostTheWorkerFindsOutAndTheReturnEndsOnce() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        String key = Scenario.mobileKey(api, wallet);
        UUID payment = Scenario.pay(api, key, 80_000);
        String participant = TestApplication.bean(TestRail.class).participantOf(organization.id);
        TestApplication.bean(TestRail.class).nextReturns(participant, TestRail.Script.LOST_ANSWER);
        Api.Reply asked = api.post(
                        "/api/v1/payments/" + payment + "/return",
                        Map.of("reason", "requested_by_holder"),
                        Keys.fresh())
                .expect(200);
        assertThat(asked.string("/latestReturn/status"))
                .as("the ledger does not know yet")
                .isEqualTo("pending");
        Footprint pending = Footprint.of(organization.id);
        // The worker asks about a return the rail left unanswered once it has waited a while (ADR 38).
        TestApplication.CLOCK.advance(java.time.Duration.ofMinutes(1));
        Jobs.resolvePendingReturns();
        Jobs.resolvePendingReturns();
        Api.Reply resolved = api.get("/api/v1/payments/" + payment).expect(200);
        assertThat(resolved.string("/status")).isEqualTo("returned");
        assertThat(resolved.string("/latestReturn/status")).isEqualTo("completed");
        assertThat(Footprint.of(organization.id).entries() - pending.entries())
                .as("the return's one entry")
                .isEqualTo(1);
        assertThat(TestApplication.bean(TestRail.class).returnsOf(participant))
                .as("the rail got the return once")
                .hasSize(1);
        Invariants.hold(organization.id);
    }

    @Test
    void theBankKeepsABatchAndItsAnswerIsLostTheLedgerSendsItAgainAndTheBankHasItOnce() {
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
                        Map.of("walletId", wallet.id(), "destinationId", destination, "amount", 300_000),
                        Keys.fresh())
                .expect(201)
                .id();
        TestBank bank = TestApplication.bean(TestBank.class);
        bank.nextUploads(participant, TestBank.Script.LOST_ANSWER);
        api.post("/api/v1/payouts/batches", null).expect(201);
        Jobs.exchangeWithTheBank();
        assertThat(api.get("/api/v1/payouts/" + payout).expect(200).string("/status"))
                .as("not known as sent yet")
                .isEqualTo("batched");
        TestApplication.CLOCK.advance(java.time.Duration.ofMinutes(2));
        Jobs.exchangeWithTheBank();
        assertThat(api.get("/api/v1/payouts/" + payout).expect(200).string("/status"))
                .isEqualTo("sent");
        assertThat(bank.uploadsOf(participant))
                .as("the bank has the batch once")
                .hasSize(1);
        bank.close(participant, Map.of());
        Jobs.exchangeWithTheBank();
        assertThat(api.get("/api/v1/payouts/" + payout).expect(200).string("/status"))
                .isEqualTo("paid");
        Invariants.hold(organization.id);
    }

    private static long payouts(UUID organizationId) {
        return TestApplication.jdbc()
                .sql("SELECT count(*) FROM payouts.payouts WHERE organization_id = :org")
                .param("org", organizationId)
                .query(Long.class)
                .single();
    }
}
