package com.iamcesarcuellar.ledger.tests.properties;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.identity.Role;
import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Invariants;
import com.iamcesarcuellar.ledger.testing.Jobs;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.Property;
import com.iamcesarcuellar.ledger.testing.Scenario;
import com.iamcesarcuellar.ledger.testing.SettlementDay;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestEvents;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import com.iamcesarcuellar.ledger.testing.TestRail;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The reconciliation (ADR 89 to 97): for any day of payments, returns and refunds, and any set of differences put in
 * its settlement file on purpose, of the five kinds and mixed (a line omitted, a phantom line, an amount altered, a line
 * duplicated, a line left for the next day), the engine finds exactly those, each with its type, none more and none less;
 * a late line closes its difference on its own the next day, or opens a late difference when its adjustment was approved
 * meanwhile; and once every adjustment is approved, nothing is left unexplained.
 */
@Tag("properties")
class ReconciliationPropertyTest {

    /** A day: its payments, which of them are returned or refunded, and the differences put in the file. */
    record Day(List<Long> payments, int returns, int refunds, List<String> differences, int phantoms, int adjustLate) {
        @Override
        public String toString() {
            return "payments " + payments + ", " + returns + " returned, " + refunds + " refunded, differences "
                    + differences + ", " + phantoms + " phantom lines, " + adjustLate + " late ones adjusted first";
        }
    }

    @Test
    void theEngineFindsExactlyTheDifferencesPutInTheFileAndLeavesNothingUnexplained() {
        Property.of("days with differences put on purpose", ReconciliationPropertyTest::day)
                .cases(5, 30)
                .check(ReconciliationPropertyTest::run);
    }

    private static Day day(SplittableRandom random) {
        List<Long> payments = new ArrayList<>();
        int count = 3 + random.nextInt(6);
        for (int index = 0; index < count; index++) {
            payments.add(Property.between(random, 100L, 5_000_000L));
        }
        List<String> differences = new ArrayList<>();
        int lines = count + 2;
        for (int index = 0; index < lines; index++) {
            differences.add(Property.pick(random, List.of("none", "none", "omit", "alter", "duplicate", "late")));
        }
        int late = (int) differences.stream().filter("late"::equals).count();
        return new Day(
                payments,
                random.nextInt(2),
                random.nextInt(2),
                differences,
                random.nextInt(3),
                late == 0 ? 0 : random.nextInt(late + 1));
    }

    private static void run(Day day) {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        Api operator = organization.member(Role.OPERATOR);
        Api admin = organization.member(Role.ADMIN);
        TestOrg.Wallet wallet = organization.wallet("customer");
        organization.fund(wallet, 50_000_000L);
        String key = Scenario.mobileKey(api, wallet);
        String participant = TestApplication.bean(TestRail.class).participantOf(organization.id);
        List<UUID> payments = new ArrayList<>();
        for (long amount : day.payments()) {
            payments.add(Scenario.pay(api, key, amount));
        }
        for (int index = 0; index < day.returns(); index++) {
            api.post(
                            "/api/v1/payments/" + payments.get(index) + "/return",
                            Map.of("reason", "requested_by_holder"),
                            Keys.fresh())
                    .expect(200);
        }
        for (int index = 0; index < day.refunds(); index++) {
            UUID payment = payments.get(payments.size() - 1 - index);
            api.post(
                            "/api/v1/payments/" + payment + "/refunds",
                            Map.of("amount", 50L, "reason", "overpayment"),
                            Keys.fresh())
                    .expect(201);
        }
        TestEvents.publish();
        TestApplication.CLOCK.advance(Duration.ofSeconds(2));

        SettlementDay first = SettlementDay.of(participant);
        List<SettlementDay.Line> settled = first.settled();
        Map<String, String> expected = new HashMap<>();
        List<String> late = new ArrayList<>();
        // Differences from the last line to the first, so that removing a line does not move the ones still to change.
        int put = Math.min(settled.size(), day.differences().size());
        for (int index = put - 1; index >= 0; index--) {
            SettlementDay.Line line = settled.get(index);
            switch (day.differences().get(index)) {
                case "omit" -> {
                    first.omit(index);
                    expected.put(line.reference(), "missing_in_rail");
                }
                case "alter" -> {
                    first.alter(index, line.amount() + 1 + index);
                    expected.put(line.reference(), "amount_mismatch");
                }
                case "duplicate" -> {
                    first.duplicate(index);
                    expected.put(line.reference(), "duplicate");
                }
                case "late" -> {
                    first.late(index);
                    expected.put(line.reference(), "missing_in_rail");
                    late.add(line.reference());
                }
                default -> {}
            }
        }
        Set<String> phantoms = new HashSet<>();
        for (int index = 0; index < day.phantoms(); index++) {
            first.addPhantom(10_000L + index);
        }
        first.file().stream()
                .filter(line -> line.reference().startsWith("TXPHANTOM"))
                .forEach(line -> phantoms.add(line.reference()));
        phantoms.forEach(reference -> expected.put(reference, "missing_in_ledger"));
        first.publish();
        reconcile(api);
        assertThat(open(organization.id))
                .as("the differences of the first file, by reference and type")
                .isEqualTo(expected);

        Set<String> adjusted = new HashSet<>(late.subList(0, Math.min(day.adjustLate(), late.size())));
        for (String reference : adjusted) {
            approve(operator, admin, organization.id, reference);
        }
        SettlementDay.of(participant).publish();
        reconcile(api);
        Map<String, String> afterLate = new HashMap<>(expected);
        late.forEach(afterLate::remove);
        adjusted.forEach(reference -> afterLate.put(reference, "late"));
        assertThat(open(organization.id))
                .as("after the next day's file carried the late lines")
                .isEqualTo(afterLate);
        for (String reference : late) {
            if (!adjusted.contains(reference)) {
                assertThat(closedHow(organization.id, reference))
                        .as("a late line without an adjustment closes on its own")
                        .contains("late");
            }
        }

        for (String reference : afterLate.keySet()) {
            approve(operator, admin, organization.id, reference);
        }
        assertThat(open(organization.id)).isEmpty();
        assertThat(api.get("/api/v1/reconciliation/proof").expect(200).number("/unexplained"))
                .as("nothing is unexplained once every adjustment is approved")
                .isZero();
        Invariants.hold(organization.id);
    }

    private static void reconcile(Api api) {
        api.post("/api/v1/reconciliation/mailbox/read", null).expect(200);
        TestEvents.publish();
        TestApplication.CLOCK.advance(Duration.ofSeconds(6));
        Jobs.reconcile();
        TestEvents.publish();
    }

    /** The open differences of the organization, by reference, with their types. */
    private static Map<String, String> open(UUID organizationId) {
        Map<String, String> open = new HashMap<>();
        TestApplication.jdbc()
                .sql("""
                        SELECT d.reference, d.type FROM reconciliation.differences d
                        WHERE d.organization_id = :org AND d.status = 'open'""")
                .param("org", organizationId)
                .query((row, number) -> open.put(row.getString("reference"), row.getString("type")))
                .list();
        return open;
    }

    private static List<String> closedHow(UUID organizationId, String reference) {
        return TestApplication.jdbc()
                .sql("""
                        SELECT closed_how FROM reconciliation.differences
                        WHERE organization_id = :org AND reference = :reference AND status = 'closed'""")
                .param("org", organizationId)
                .param("reference", reference)
                .query(String.class)
                .list();
    }

    /** An operator proposes the adjustment of the open difference of that reference and an admin approves it. */
    private static void approve(Api operator, Api admin, UUID organizationId, String reference) {
        UUID difference = TestApplication.jdbc()
                .sql("""
                        SELECT id FROM reconciliation.differences
                        WHERE organization_id = :org AND reference = :reference AND status = 'open'""")
                .param("org", organizationId)
                .param("reference", reference)
                .query(UUID.class)
                .single();
        Api.Reply proposal = operator.post(
                        "/api/v1/reconciliation/differences/" + difference + "/adjustments",
                        Map.of("note", "Adjust " + reference),
                        Keys.fresh())
                .expect(201);
        admin.post(
                        "/api/v1/reconciliation/adjustments/" + proposal.id() + "/approve",
                        Map.of("note", "Approved"),
                        Keys.fresh())
                .expect(200);
    }
}
