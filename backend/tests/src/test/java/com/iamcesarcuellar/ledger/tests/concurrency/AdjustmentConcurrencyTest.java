package com.iamcesarcuellar.ledger.tests.concurrency;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.identity.Role;
import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Concurrency;
import com.iamcesarcuellar.ledger.testing.Invariants;
import com.iamcesarcuellar.ledger.testing.Jobs;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.Scenario;
import com.iamcesarcuellar.ledger.testing.SettlementDay;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestEvents;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import com.iamcesarcuellar.ledger.testing.TestRail;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The adjustments of reconciliation (ADR 94, 95): several approvers on the same proposal at once make one entry;
 * and a proposal made while its difference closes on its own (its late line arriving with the next day's file) ends with
 * no adjusting entry either way: refused because the difference is closed, or cancelled when it closes.
 */
@Tag("concurrency")
class AdjustmentConcurrencyTest {

    @Test
    void approversAtOnceMakeOneEntryAndAProposalRacingItsDifferenceMakesNone() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        Api operator = organization.member(Role.OPERATOR);
        List<Api> approvers = new ArrayList<>();
        approvers.add(organization.owner());
        for (int index = 0; index < 3; index++) {
            approvers.add(organization.member(Role.ADMIN));
        }
        TestOrg.Wallet wallet = organization.wallet("customer");
        String key = Scenario.mobileKey(api, wallet);
        String participant = TestApplication.bean(TestRail.class).participantOf(organization.id);
        for (int round = 1; round <= Concurrency.rounds(); round++) {
            Scenario.pay(api, key, 50_000L + round);
            Scenario.pay(api, key, 60_000L + round);
            TestEvents.publish();
            SettlementDay day = SettlementDay.of(participant);
            int lines = day.settled().size();
            day.addPhantom(70_000L + round);
            day.late(lines - 1);
            day.publish();
            reconcile(api);
            List<UUID> open = TestApplication.jdbc()
                    .sql("""
                            SELECT id FROM reconciliation.differences WHERE organization_id = :org AND status = 'open'
                            ORDER BY type""")
                    .param("org", organization.id)
                    .query(UUID.class)
                    .list();
            assertThat(open).as("a phantom line and a late one").hasSize(2);
            UUID phantom = difference(organization.id, "missing_in_ledger");
            UUID lateOne = difference(organization.id, "missing_in_rail");

            UUID proposal = operator.post(
                            "/api/v1/reconciliation/differences/" + phantom + "/adjustments",
                            Map.of("note", "Adjust the phantom line"),
                            Keys.fresh())
                    .expect(201)
                    .id();
            List<Api.Reply> approvals = Concurrency.round(
                    "approvers on one proposal",
                    approvers.size() * 4,
                    approvers.size() * 4,
                    number -> Concurrency.noServerError(
                            approvers
                                    .get(number % approvers.size())
                                    .post(
                                            "/api/v1/reconciliation/adjustments/" + proposal + "/approve",
                                            Map.of("note", "Approved"),
                                            Keys.fresh()),
                            "an approval"));
            assertThat(approvals.stream().filter(reply -> reply.status() == 200).count())
                    .as("approvals that won")
                    .isEqualTo(1);
            assertThat(approvals).allMatch(reply -> reply.status() == 200 || reply.status() == 409);
            assertThat(adjustments(organization.id, phantom))
                    .as("adjusting entries of the phantom line")
                    .isEqualTo(1);

            SettlementDay.of(participant).publish();
            api.post("/api/v1/reconciliation/mailbox/read", null).expect(200);
            TestEvents.publish();
            TestApplication.CLOCK.advance(Duration.ofSeconds(6));
            List<Object> raced = Concurrency.round("a proposal while its difference closes", 2, 2, number -> {
                if (number == 0) {
                    Jobs.reconcile();
                    return null;
                }
                return Concurrency.noServerError(
                        operator.post(
                                "/api/v1/reconciliation/differences/" + lateOne + "/adjustments",
                                Map.of("note", "Adjust the late line"),
                                Keys.fresh()),
                        "a proposal");
            });
            TestEvents.publish();
            assertThat(TestApplication.jdbc()
                            .sql("SELECT status FROM reconciliation.differences WHERE id = :id")
                            .param("id", lateOne)
                            .query(String.class)
                            .single())
                    .as("the late line closed its difference")
                    .isEqualTo("closed");
            assertThat(adjustments(organization.id, lateOne))
                    .as("no adjusting entry for a line that was only late")
                    .isZero();
            assertThat(TestApplication.jdbc()
                            .sql("""
                            SELECT count(*) FROM reconciliation.resolutions WHERE difference_id = :id AND status = 'pending'""")
                            .param("id", lateOne)
                            .query(Long.class)
                            .single())
                    .as("no proposal is left pending on a closed difference")
                    .isZero();
            assertThat(raced).hasSize(2);
            Invariants.hold(organization.id);
        }
    }

    private static void reconcile(Api api) {
        api.post("/api/v1/reconciliation/mailbox/read", null).expect(200);
        TestEvents.publish();
        TestApplication.CLOCK.advance(Duration.ofSeconds(6));
        Jobs.reconcile();
        TestEvents.publish();
    }

    private static UUID difference(UUID organizationId, String type) {
        return TestApplication.jdbc()
                .sql("""
                        SELECT id FROM reconciliation.differences WHERE organization_id = :org AND status = 'open'
                        AND type = :type""")
                .param("org", organizationId)
                .param("type", type)
                .query(UUID.class)
                .single();
    }

    private static long adjustments(UUID organizationId, UUID difference) {
        return TestApplication.jdbc()
                .sql("""
                        SELECT count(*) FROM ledger.entries e JOIN reconciliation.resolutions r ON r.id = e.origin_id
                        WHERE e.organization_id = :org AND e.kind = 'reconciliation_adjustment' AND r.difference_id = :id""")
                .param("org", organizationId)
                .param("id", difference)
                .query(Long.class)
                .single();
    }
}
