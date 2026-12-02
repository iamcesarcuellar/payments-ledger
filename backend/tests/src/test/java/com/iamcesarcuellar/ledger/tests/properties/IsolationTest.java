package com.iamcesarcuellar.ledger.tests.properties;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.Operations;
import com.iamcesarcuellar.ledger.testing.RunCounters;
import com.iamcesarcuellar.ledger.testing.Scenario;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.TestFactory;

/**
 * Isolation between organizations, complete and not at random (ADR 8): for every operation that takes an
 * identifier, the identifier of a resource of another organization (the scenario's, which has one of every kind) answers
 * 404 to an owner of this organization, with a valid body so that nothing but the lookup can refuse it, and reads and
 * writes nothing of the other organization: its rows, table by table, are the same before and after every request, and
 * no answer carries its identifiers.
 */
@Tag("properties")
class IsolationTest {

    /** Which of the scenario's identifiers each path variable names. */
    private static final Map<String, String> VARIABLES = Map.ofEntries(
            Map.entry("accountId", "customAccount"),
            Map.entry("entryId", "manualEntry"),
            Map.entry("holdId", "activeHold"),
            Map.entry("walletId", "customerWallet"),
            Map.entry("keyId", "cancelledKey"),
            Map.entry("destinationId", "destination"),
            Map.entry("paymentId", "merchantPayment"),
            Map.entry("refundId", "refund"),
            Map.entry("payoutId", "paidPayout"),
            Map.entry("batchId", "batch"),
            Map.entry("webhookId", "webhook"),
            Map.entry("deliveryId", "delivery"),
            Map.entry("fileId", "settlementFile"),
            Map.entry("differenceId", "difference"),
            Map.entry("adjustmentId", "pendingResolution"),
            Map.entry("tokenId", "revokedToken"),
            Map.entry("userId", "viewerUser"),
            Map.entry("invitationId", "openInvitation"),
            Map.entry("ruleId", "withholdingRule"),
            Map.entry("number", "sealNumber"));

    /** A valid body for each write that takes an identifier, so that only the lookup can refuse it. */
    private static final Map<String, Object> BODIES = Map.ofEntries(
            Map.entry("PATCH /api/v1/accounts/{accountId}", Map.of("name", "Renamed by another organization")),
            Map.entry(
                    "POST /api/v1/entries/{entryId}/reverse",
                    Map.of("description", "Reversal from another organization")),
            Map.entry(
                    "POST /api/v1/holds/{holdId}/capture",
                    Map.of("amount", 1, "destinations", List.of(Map.of("accountId", UUID.randomUUID(), "amount", 1)))),
            Map.entry("PUT /api/v1/wallets/{walletId}/holder/document", Map.of("type", "cc", "number", "9990000777")),
            Map.entry("POST /api/v1/wallets/{walletId}/payment-keys", Map.of("type", "mobile", "value", "3991112222")),
            Map.entry(
                    "POST /api/v1/wallets/{walletId}/payout-destinations",
                    Map.of("bankCode", "9001", "accountType", "savings", "accountNumber", "1234567890")),
            Map.entry("POST /api/v1/wallets/{walletId}/pricing/fee", Map.of("rate", 100, "fixedAmount", 0)),
            Map.entry("POST /api/v1/wallets/{walletId}/pricing/release", Map.of("delaySeconds", 60)),
            Map.entry("POST /api/v1/payments/{paymentId}/return", Map.of("reason", "requested_by_holder")),
            Map.entry("POST /api/v1/payments/{paymentId}/refunds", Map.of("amount", 1, "reason", "goods_returned")),
            Map.entry("POST /api/v1/reconciliation/differences/{differenceId}/adjustments", Map.of("note", "Not ours")),
            Map.entry("POST /api/v1/reconciliation/adjustments/{adjustmentId}/approve", Map.of("note", "Not ours")),
            Map.entry("POST /api/v1/reconciliation/adjustments/{adjustmentId}/reject", Map.of("note", "Not ours")),
            Map.entry("POST /api/v1/reconciliation/adjustments/{adjustmentId}/withdraw", Map.of()),
            Map.entry("PATCH /api/v1/organization/members/{userId}", Map.of("role", "viewer")),
            Map.entry(
                    "POST /api/v1/pricing/withholdings/{ruleId}/versions",
                    Map.of("name", "Not ours", "rate", 100, "enabled", false)));

    private static Scenario victim;
    private static Api intruder;
    private static final Map<String, String> values = new HashMap<>();

    @BeforeAll
    static void organizations() {
        victim = Scenario.full();
        intruder = TestOrg.create().owner();
        victim.ids.forEach((name, id) -> values.put(name, id.toString()));
        values.put("customerWallet", victim.customer.id().toString());
        values.put("sealNumber", "1");
    }

    @TestFactory
    Stream<DynamicTest> anIdentifierOfAnotherOrganizationAnswers404AndTouchesNothingOfIt() {
        List<Operations.Operation> withIdentifiers = Operations.all().stream()
                .filter(operation -> !operation.variables().isEmpty())
                .toList();
        assertThat(withIdentifiers).as("operations that take an identifier").hasSizeGreaterThan(40);
        List<DynamicTest> tests = new ArrayList<>();
        for (Operations.Operation operation : withIdentifiers) {
            tests.add(DynamicTest.dynamicTest(operation.toString(), () -> {
                Map<String, String> filled = new LinkedHashMap<>();
                for (String variable : operation.variables().keySet()) {
                    String name = VARIABLES.get(variable);
                    assertThat(name)
                            .as("the scenario names a resource for {" + variable + "} of " + operation)
                            .isNotNull();
                    filled.put(variable, values.get(name));
                }
                Map<String, String> before = rows(victim.org.id);
                Api.Request request = intruder.request(operation.method(), Operations.fill(operation, filled));
                if (operation.writes()) {
                    request.body(BODIES.get(operation.method() + " " + operation.path()))
                            .key(Keys.fresh());
                }
                Api.Reply reply = request.send();
                RunCounters.property("isolation (every operation with an identifier)", 1, 0);
                assertThat(reply.status())
                        .as(operation + " with another organization's identifier → " + reply.text())
                        .isEqualTo(404);
                assertThat(reply.text())
                        .as("the answer carries nothing of the other organization")
                        .doesNotContain(victim.org.id.toString())
                        .doesNotContain(victim.customer.reference());
                assertThat(rows(victim.org.id))
                        .as("the other organization's rows after " + operation)
                        .isEqualTo(before);
            }));
        }
        return tests.stream();
    }

    /** A fingerprint of every row of the organization, table by table. */
    private static Map<String, String> rows(UUID organizationId) {
        Map<String, String> fingerprints = new LinkedHashMap<>();
        List<String> tables =
                TestApplication.jdbc().sql("""
                        SELECT c.table_schema || '.' || c.table_name FROM information_schema.columns c
                        JOIN information_schema.tables t ON t.table_schema = c.table_schema AND t.table_name = c.table_name
                        WHERE c.column_name = 'organization_id' AND t.table_type = 'BASE TABLE'
                          AND c.table_schema NOT IN ('pg_catalog', 'information_schema') ORDER BY 1""").query(String.class).list();
        for (String table : tables) {
            fingerprints.put(
                    table,
                    TestApplication.jdbc()
                            .sql("SELECT coalesce(md5(string_agg(t::text, '|' ORDER BY t::text)), " + "'none') FROM "
                                    + table + " t WHERE organization_id = :org")
                            .param("org", organizationId)
                            .query(String.class)
                            .single());
        }
        return fingerprints;
    }
}
