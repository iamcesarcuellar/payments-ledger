package com.iamcesarcuellar.ledger.tests.stack;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.identity.Role;
import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Await;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.Stack;
import com.iamcesarcuellar.ledger.testing.StackScenario;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * Whole paths of the money through the stack under test (ADR 143), through the API, the simulated rail and bank, Kafka
 * and the workers: each step waits for its outcome. At the end of each path every fact of the organization reached the
 * movements projection once and, for the types a webhook takes, the simulator's test receiver once with a signature it
 * verified; and the organization's invariants hold, evaluated by the stack's worker as make invariants does.
 */
@Tag("stack")
class FlowsTest {

    /**
     * A payment comes in through the rail and is charged its fee and VAT; its net is held by the release schedule and
     * released by the worker; a payout is requested, its batch is closed and sent, and the bank pays it; the rail's
     * settlement file arrives with a line the ledger lacks, the file is reconciled, an adjustment is proposed by one
     * person and approved by another; the ledger is sealed and its chain verifies.
     */
    @Test
    void aPaymentInAndAPayoutOutReconciledSealedAndVerified() {
        TestOrg organization = TestOrg.create();
        Api owner = organization.owner();
        Api admin = organization.member(Role.ADMIN);
        Api api = organization.api();
        String receiver = receiverFor(api);
        pricing(api, 60);
        TestOrg.Wallet merchant = merchant(organization);
        String key = StackScenario.mobileKey(api, merchant);
        String participant = StackScenario.participant(organization.id);

        JsonNode payment = StackScenario.pay(api, key, 1_500_000);
        long net = payment.at("/charges/net").asLong();
        assertThat(payment.at("/charges/charged").asLong())
                .as("the fee and its VAT")
                .isPositive();
        assertThat(net).isEqualTo(1_500_000 - payment.at("/charges/charged").asLong());
        assertThat(payment.path("releaseHoldId").asString(null))
                .as("the release schedule keeps the net apart")
                .isNotNull();
        String release = payment.path("releaseHoldId").asString();
        Await.until(
                "the worker releasing the net",
                StackScenario.WAIT,
                () -> "expired"
                        .equals(api.get("/api/v1/holds/" + release).expect(200).string("/status")));
        assertThat(api.get("/api/v1/wallets/" + merchant.id()).expect(200).number("/account/balance/available"))
                .as("the net is available")
                .isEqualTo(net);

        StackScenario.deposit(participant, 50_000_000);
        UUID destination = api.post(
                        "/api/v1/wallets/" + merchant.id() + "/payout-destinations",
                        Map.of("bankCode", "9001", "accountType", "savings", "accountNumber", accountNumber()),
                        Keys.fresh())
                .expect(201)
                .id();
        UUID payout = api.post(
                        "/api/v1/payouts",
                        Map.of("walletId", merchant.id(), "destinationId", destination, "amount", 500_000),
                        Keys.fresh())
                .expect(201)
                .id();
        api.post("/api/v1/payouts/batches", null).expect(201);
        Await.until(
                "the worker sending the batch to the bank",
                StackScenario.WAIT,
                () -> "sent".equals(payoutStatus(api, payout)));
        StackScenario.closeBankDay();
        Await.until("the bank's answer applied", StackScenario.WAIT, () -> "paid".equals(payoutStatus(api, payout)));

        StackScenario.askDifferences(participant, 0, 1, 0, 0, 0);
        StackScenario.closeRailDay();
        JsonNode file = StackScenario.reconciled(api, 1);
        assertThat(file.path("status").asString(null)).isEqualTo("reconciled");
        List<JsonNode> open = new ArrayList<>();
        api.get("/api/v1/reconciliation/differences?status=open")
                .expect(200)
                .at("/items")
                .forEach(open::add);
        assertThat(open)
                .as("the line the simulator put on purpose")
                .singleElement()
                .satisfies(difference ->
                        assertThat(difference.path("type").asString(null)).isEqualTo("missing_in_ledger"));
        String difference = open.getFirst().path("id").asString();
        UUID adjustment = owner.post(
                        "/api/v1/reconciliation/differences/" + difference + "/adjustments",
                        Map.of("note", "A synthetic note"),
                        Keys.fresh())
                .expect(201)
                .id();
        admin.post(
                        "/api/v1/reconciliation/adjustments/" + adjustment + "/approve",
                        Map.of("note", "A synthetic note"),
                        Keys.fresh())
                .expect(200);
        assertThat(api.get("/api/v1/reconciliation/differences/" + difference)
                        .expect(200)
                        .string("/difference/status"))
                .isEqualTo("closed");

        Stack.awaitQuiet(StackScenario.WAIT);
        owner.post("/api/v1/seals", null).expect(200);
        Api.Reply verified = owner.get("/api/v1/seals/verification").expect(200);
        assertThat(verified.at("/intact").asBoolean()).as(verified.text()).isTrue();
        assertThat(owner.get("/api/v1/seals/status").expect(200).number("/waitingEntries"))
                .isZero();

        everyFactOnceInTheProjection(organization.id);
        everyEventOnceAsAVerifiedWebhook(organization.id, receiver);
        StackScenario.invariantsHold(organization.id);
    }

    /** A payment is returned whole and another refunded in part, through the rail, each with its events and webhooks. */
    @Test
    void aReturnAndARefundThroughTheRail() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String receiver = receiverFor(api);
        pricing(api, 0);
        TestOrg.Wallet merchant = merchant(organization);
        String key = StackScenario.mobileKey(api, merchant);
        JsonNode returned = StackScenario.pay(api, key, 800_000);
        JsonNode refunded = StackScenario.pay(api, key, 900_000);

        String returnPath = "/api/v1/payments/" + returned.path("id").asString();
        api.post(returnPath + "/return", Map.of("reason", "requested_by_holder"), Keys.fresh())
                .expect(200);
        Await.until(
                "the rail settling the return",
                StackScenario.WAIT,
                () -> "returned".equals(api.get(returnPath).expect(200).string("/status")));
        String refundPath = "/api/v1/payments/" + refunded.path("id").asString();
        api.post(refundPath + "/refunds", Map.of("amount", 200_000, "reason", "goods_returned"), Keys.fresh())
                .expect(201);
        Await.until(
                "the rail settling the refund",
                StackScenario.WAIT,
                () -> api.get(refundPath).expect(200).number("/refundedAmount") == 200_000);

        Stack.awaitQuiet(StackScenario.WAIT);
        everyFactOnceInTheProjection(organization.id);
        everyEventOnceAsAVerifiedWebhook(organization.id, receiver);
        StackScenario.invariantsHold(organization.id);
    }

    /**
     * Every line of every entry of the organization is in the movements projection, once, with its amount and side. The
     * worker goes on recording entries while the check runs (the bank's answers to the payouts), so the check is of the
     * entries recorded before it began, and it ends on one reading of the counts where the projection has caught up
     * with every such entry committed by then: an entry recorded before the cut whose transaction commits after that
     * reading is left out, as the entries recorded after the cut are.
     */
    static void everyFactOnceInTheProjection(UUID organizationId) {
        Timestamp cut = Timestamp.from(Instant.now());
        String counts = """
                SELECT
                  (SELECT count(*) FROM ledger.entry_lines l
                   JOIN ledger.entries e ON e.organization_id = l.organization_id AND e.id = l.entry_id
                   WHERE l.organization_id = :org AND e.recorded_at < :cut) AS lines,
                  (SELECT count(*) FROM ledger.movements m
                   JOIN ledger.entries e ON e.organization_id = m.organization_id AND e.id = m.entry_id
                   WHERE m.organization_id = :org AND e.recorded_at < :cut) AS movements,
                  (SELECT count(*) FROM ledger.entry_lines l
                   JOIN ledger.entries e ON e.organization_id = l.organization_id AND e.id = l.entry_id
                   LEFT JOIN ledger.movements m ON m.entry_id = l.entry_id AND m.line_no = l.line_no
                     AND m.account_id = l.account_id AND m.amount = l.amount AND m.side = l.side
                   WHERE l.organization_id = :org AND e.recorded_at < :cut AND m.entry_id IS NULL) AS missing""";
        AtomicReference<Map<String, Object>> reading = new AtomicReference<>();
        Await.until("every line recorded before " + cut + " in the projection", Duration.ofMinutes(2), () -> {
            Map<String, Object> read = Stack.jdbc()
                    .sql(counts)
                    .param("org", organizationId)
                    .param("cut", cut)
                    .query()
                    .singleRow();
            reading.set(read);
            if ((Long) read.get("movements") > (Long) read.get("lines")) {
                // More movements than lines is a line projected twice: waiting does not undo it.
                throw new AssertionError("more movements than lines: " + read);
            }
            return (Long) read.get("missing") == 0L;
        });
        Map<String, Object> mismatch = reading.get();
        assertThat(mismatch.get("missing"))
                .as("lines without their movement: " + mismatch)
                .isEqualTo(0L);
        assertThat(mismatch.get("movements"))
                .as("a movement per line: " + mismatch)
                .isEqualTo(mismatch.get("lines"));
    }

    /**
     * Every event of the organization of a type the destination takes has one delivery, delivered, and the simulator's
     * receiver got it with a signature it verified against the destination's secret; and no delivery is of an event the
     * outbox never had. The worker goes on writing events while the check runs (a payment whose deadline passed, the
     * bank's answers), so the check is of the events written before it began, and it ends on one reading where every
     * such event committed by then is delivered: an event written before the cut whose transaction commits after that
     * reading is left out, as the events written after the cut are. The outbox keeps every event for days, longer than
     * any run of the stack.
     */
    static void everyEventOnceAsAVerifiedWebhook(UUID organizationId, String receiver) {
        Timestamp cut = Timestamp.from(Instant.now());
        String webhookEvents = " o.organization_id = :org AND o.occurred_at < :cut"
                + " AND o.topic IN ('ledger.payments.v1', 'ledger.payouts.v1', 'ledger.reconciliation.v1') ";
        Map<String, Long> deliveries = new HashMap<>();
        // A delivery whose attempt failed while a worker was down waits for its next attempt: up to a few minutes.
        Await.until("every event written before " + cut + " delivered", Duration.ofMinutes(4), () -> {
            Map<String, Long> all = new HashMap<>();
            Map<String, Long> delivered = new HashMap<>();
            Stack.jdbc()
                    .sql("SELECT o.event_id::text AS event, count(d.id) AS deliveries,"
                            + " count(d.id) FILTER (WHERE d.status = 'delivered') AS delivered FROM common.outbox o"
                            + " LEFT JOIN webhooks.deliveries d ON d.event_id = o.event_id WHERE" + webhookEvents
                            + "GROUP BY o.event_id")
                    .param("org", organizationId)
                    .param("cut", cut)
                    .query((row, number) -> {
                        all.put(row.getString("event"), row.getLong("deliveries"));
                        delivered.put(row.getString("event"), row.getLong("delivered"));
                        return null;
                    })
                    .list();
            all.forEach((event, count) -> {
                if (count > 1) {
                    // Two deliveries of one event to one destination: waiting does not undo them.
                    throw new AssertionError("event " + event + " has " + count + " deliveries");
                }
            });
            deliveries.clear();
            deliveries.putAll(all);
            return delivered.values().stream().allMatch(count -> count == 1L);
        });
        assertThat(deliveries)
                .as("the organization's events that webhooks take")
                .isNotEmpty();
        assertThat(deliveries.values()).as("one delivery per event").containsOnly(1L);
        assertThat(Stack.jdbc()
                        .sql("""
                                SELECT count(*) FROM webhooks.deliveries d
                                WHERE d.organization_id = :org AND d.event_occurred_at < :cut
                                  AND NOT EXISTS (SELECT 1 FROM common.outbox o WHERE o.event_id = d.event_id)""")
                        .param("org", organizationId)
                        .param("cut", cut)
                        .query(Long.class)
                        .single())
                .as("deliveries of events the outbox never had")
                .isZero();
        List<String> events = List.copyOf(deliveries.keySet());
        // What the simulator's receiver kept of each event: at least one copy whose signature it verified.
        Map<String, Boolean> received = new HashMap<>();
        Stack.jdbc()
                .sql("SELECT event_id, signature_valid FROM receiver.received WHERE receiver = :receiver")
                .param("receiver", receiver)
                .query((row, number) -> received.merge(
                        row.getString("event_id"), row.getBoolean("signature_valid"), Boolean::logicalOr))
                .list();
        events.forEach(event -> assertThat(received.get(event))
                .as("the signature of " + event + " verified")
                .isTrue());
    }

    /** A destination at a new test receiver of the simulator, taking every type offered; answers the receiver's name. */
    static String receiverFor(Api api) {
        String name = "flow-" + UUID.randomUUID().toString().substring(0, 8);
        List<String> types = new ArrayList<>();
        api.get("/api/v1/webhooks/event-types")
                .expect(200)
                .at("/items")
                .forEach(item -> types.add(item.get("type").asString()));
        Api.Reply destination = api.post(
                        "/api/v1/webhooks",
                        Map.of(
                                "url",
                                "http://simulator:8080/webhooks/" + name,
                                "description",
                                "The simulator's test receiver",
                                "eventTypes",
                                types),
                        Keys.fresh())
                .expect(201);
        Stack.simulator("PUT", "/api/v1/webhook-receivers/" + name, Map.of("secret", destination.string("/secret")))
                .expect(200);
        return name;
    }

    /** The organization's prices: an agent, a fee with its VAT, and a release delay of that many seconds. */
    static void pricing(Api api, int releaseSeconds) {
        api.post(
                        "/api/v1/pricing/agent",
                        Map.of(
                                "legalName",
                                "Synthetic agent SAS",
                                "nit",
                                "999000111-4",
                                "address",
                                "Calle 10 # 00-00 (synthetic)",
                                "city",
                                "Medellín"),
                        Keys.fresh())
                .expect(201);
        api.post("/api/v1/pricing/fee", Map.of("rate", 1200, "fixedAmount", 30_000), Keys.fresh())
                .expect(201);
        api.post("/api/v1/pricing/vat", Map.of("rate", 19_000), Keys.fresh()).expect(201);
        api.post("/api/v1/pricing/release", Map.of("delaySeconds", releaseSeconds), Keys.fresh())
                .expect(201);
    }

    /** A merchant's wallet in COP, with the holder's NIT. */
    static TestOrg.Wallet merchant(TestOrg organization) {
        TestOrg.Wallet merchant = organization.wallet("merchant");
        organization
                .api()
                .put(
                        "/api/v1/wallets/" + merchant.id() + "/holder/document",
                        Map.of("type", "nit", "number", "999000222-3"))
                .expect(200);
        return merchant;
    }

    /** An account number of ten digits that the simulated bank pays (it ends in none of 0001, 0004, 0006 or 0090). */
    static String accountNumber() {
        return "40" + String.format("%05d", ThreadLocalRandom.current().nextInt(100_000)) + "201";
    }

    static String payoutStatus(Api api, UUID payout) {
        return api.get("/api/v1/payouts/" + payout).expect(200).string("/status");
    }
}
