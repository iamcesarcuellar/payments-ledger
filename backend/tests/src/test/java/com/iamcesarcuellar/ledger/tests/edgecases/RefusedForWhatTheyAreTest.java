package com.iamcesarcuellar.ledger.tests.edgecases;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Footprint;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import com.iamcesarcuellar.ledger.testing.TestRail;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A request is refused for what is wrong with it, not for something else on the way: a key the ledger would refuse is
 * refused before the rail is asked anything, even when the rail would not have answered; and an adjustment of an
 * organization that was never reconciled is not found, rather than its difference.
 */
@Tag("edge-cases")
class RefusedForWhatTheyAreTest {

    @Test
    void aKeyTheLedgerRefusesIsRefusedAsSuchBeforeTheRailIsAsked() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        TestRail rail = TestApplication.bean(TestRail.class);
        rail.silenceNextEnrollment(organization.id);
        Footprint before = Footprint.of(organization.id);
        Api.Reply invalid = api.post(
                "/api/v1/wallets/" + wallet.id() + "/payment-keys",
                Map.of("type", "mobile", "value", "12345"),
                Keys.fresh());
        assertThat(invalid.status()).as(invalid.text()).isEqualTo(422);
        assertThat(invalid.problem()).isEqualTo("key-value-invalid");
        Api.Reply document =
                api.post("/api/v1/wallets/" + wallet.id() + "/payment-keys", Map.of("type", "document"), Keys.fresh());
        assertThat(document.problem()).as(document.text()).isEqualTo("key-type-not-allowed");
        assertThat(rail.askedToEnroll(organization.id))
                .as("the rail was not asked")
                .isFalse();
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        Api.Reply unanswered = api.post(
                "/api/v1/wallets/" + wallet.id() + "/payment-keys",
                Map.of(
                        "type",
                        "mobile",
                        "value",
                        "3"
                                + String.format(
                                        "%09d",
                                        Math.floorMod(UUID.randomUUID().getLeastSignificantBits(), 1_000_000_000L))),
                Keys.fresh());
        assertThat(unanswered.status())
                .as("a valid key while the rail is silent → " + unanswered.text())
                .isEqualTo(503);
        assertThat(unanswered.problem()).isEqualTo("rail-unavailable");
    }

    /**
     * A return lets its payment's release schedule go inside its own transaction. When the schedule's hold ended
     * meanwhile (the worker expired it first), asking to release it and catching the refusal marked that transaction for
     * rollback, and the return was answered 500; the release that says whether it released anything refuses nothing.
     */
    @Test
    void aHoldThatEndedMeanwhileIsLeftAsItIsWithoutRollingBackTheTransactionThatAsked() {
        TestOrg organization = TestOrg.create();
        TestOrg.Wallet wallet = organization.wallet("customer");
        organization.fund(wallet, 10_000);
        UUID hold = organization
                .api()
                .post(
                        "/api/v1/holds",
                        Map.of(
                                "accountId",
                                wallet.accountId(),
                                "amount",
                                1_000,
                                "currency",
                                "COP",
                                "description",
                                "Ends meanwhile",
                                "expiresIn",
                                60),
                        Keys.fresh())
                .expect(201)
                .id();
        TestApplication.CLOCK.advance(java.time.Duration.ofSeconds(61));
        com.iamcesarcuellar.ledger.testing.Jobs.expireHolds();
        com.iamcesarcuellar.ledger.ledger.Holds holds =
                TestApplication.bean(com.iamcesarcuellar.ledger.ledger.Holds.class);
        org.springframework.transaction.support.TransactionTemplate transactions =
                new org.springframework.transaction.support.TransactionTemplate(
                        TestApplication.bean(org.springframework.transaction.PlatformTransactionManager.class));
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
                    try {
                        holds.release(organization.id, hold, organization.ownerId);
                    } catch (com.iamcesarcuellar.ledger.common.problem.ApiProblem refused) {
                        assertThat(refused.slug()).isEqualTo("hold-not-active");
                    }
                }))
                .as("a refusal caught inside the transaction still rolls it back")
                .isInstanceOf(org.springframework.transaction.UnexpectedRollbackException.class);
        io.micrometer.core.instrument.MeterRegistry meters =
                TestApplication.bean(io.micrometer.core.instrument.MeterRegistry.class);
        double refusedBefore = meters.find("ledger.holds.rejected").counters().stream()
                .mapToDouble(io.micrometer.core.instrument.Counter::count)
                .sum();
        Boolean released =
                transactions.execute(status -> holds.releaseIfActive(organization.id, hold, organization.ownerId));
        assertThat(released)
                .as("the hold had ended: nothing released, nothing refused")
                .isFalse();
        assertThat(meters.find("ledger.holds.rejected").counters().stream()
                        .mapToDouble(io.micrometer.core.instrument.Counter::count)
                        .sum())
                .as("hold operations counted as refused, by a release that refused nobody")
                .isEqualTo(refusedBefore);
        assertThat(organization.api().get("/api/v1/holds/" + hold).expect(200).string("/status"))
                .isEqualTo("expired");
    }

    @Test
    void anAdjustmentOfAnOrganizationNeverReconciledIsNotFound() {
        TestOrg organization = TestOrg.create();
        Api owner = organization.owner();
        UUID unknown = UUID.randomUUID();
        Map<String, Object> note = Map.of("note", "Synthetic note");
        for (String action : new String[] {"approve", "reject", "withdraw"}) {
            Api.Reply reply = owner.post(
                    "/api/v1/reconciliation/adjustments/" + unknown + "/" + action,
                    "withdraw".equals(action) ? null : note,
                    Keys.fresh());
            assertThat(reply.status()).as(action + " → " + reply.text()).isEqualTo(404);
            assertThat(reply.problem()).as(action).isEqualTo("adjustment-not-found");
        }
    }
}
