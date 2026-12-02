package com.iamcesarcuellar.ledger.testing;

import com.iamcesarcuellar.ledger.common.jobs.JobStatusMonitor;
import com.iamcesarcuellar.ledger.identity.Role;
import com.iamcesarcuellar.ledger.payments.KeyType;
import com.iamcesarcuellar.ledger.payments.StatusReason;
import com.iamcesarcuellar.ledger.simulator.bank.BankMessages;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

/**
 * One organization with something of every kind, made through the API and the worker's jobs as the product makes it
 * (ADR 128): members of each role and tokens, a custom account, wallets with documents and keys, entries and a reversal,
 * holds that are active, captured, released and expired, prices of every kind, payments completed (with charges and a
 * release hold), rejected, failed, unapplied, returned and refunded, payouts requested, cancelled, paid, rejected and
 * returned (one of them after its return waited), webhook deliveries with their attempts, a reconciled settlement file
 * with differences, a proposal approved and one rejected, a seal, and an evaluation of the invariants. The guarantees take
 * their base rows from it, and the isolation tests use its identifiers from another organization. It is built once per
 * run, the first time a test asks for it.
 */
public final class Scenario {

    private static Scenario built;

    public final TestOrg org;
    public final Api admin;
    public final Api operator;
    public final Api viewer;
    public final TestOrg.Wallet customer;
    public final TestOrg.Wallet merchant;
    public final TestOrg.Wallet spare;
    /** A wallet whose holder has no document, no key and no money. */
    public final TestOrg.Wallet plain;

    public final Map<String, UUID> ids = new LinkedHashMap<>();
    public final Map<String, String> values = new LinkedHashMap<>();
    private final WebhookReceiver receiver = WebhookReceiver.start();

    private Scenario() {
        org = TestOrg.create();
        admin = org.member(Role.ADMIN);
        operator = org.member(Role.OPERATOR);
        TestOrg.Person viewerPerson = org.memberPerson(Role.VIEWER);
        viewer = viewerPerson.session().in(org.id);
        ids.put("viewerUser", viewerPerson.userId());
        ids.put(
                "openInvitation",
                org.owner()
                        .post(
                                "/api/v1/organization/invitations",
                                Map.of("email", TestOrg.Person.newEmail(), "role", "operator"))
                        .expect(201)
                        .id());
        customer = org.wallet("customer");
        merchant = org.wallet("merchant");
        spare = org.wallet("customer");
        plain = org.wallet("customer");
    }

    /** The scenario of this run, built the first time it is asked for. */
    public static synchronized Scenario full() {
        if (built == null) {
            Scenario scenario = new Scenario();
            scenario.build();
            built = scenario;
        }
        return built;
    }

    public UUID id(String name) {
        UUID id = ids.get(name);
        if (id == null) {
            throw new IllegalArgumentException("The scenario has no " + name + "; it has " + ids.keySet());
        }
        return id;
    }

    private void build() {
        Api api = org.api();
        tokens();
        accounts(api);
        entriesAndHolds(api);
        pricing(api);
        payments(api);
        payouts(api);
        webhooks(api);
        reconciliation(api);
        api.post("/api/v1/seals", null).expect(200);
        TestEvents.publish();
        api.post("/api/v1/invariants/evaluations", null);
        TestApplication.bean(JobStatusMonitor.class).measure();
    }

    private void tokens() {
        Api.Reply revoked = org.owner()
                .post("/api/v1/organization/tokens", Map.of("name", "revoked token", "scopes", List.of("entries.view")))
                .expect(201);
        org.owner()
                .post("/api/v1/organization/tokens/" + revoked.id() + "/revoke", null)
                .expect(200);
        ids.put("revokedToken", revoked.id());
    }

    private void accounts(Api api) {
        UUID expenses = null;
        for (JsonNode account : api.get("/api/v1/accounts").expect(200).at("/items")) {
            if ("5000".equals(account.get("code").asString())) {
                expenses = UUID.fromString(account.get("id").asString());
            }
        }
        Api.Reply custom = api.post(
                        "/api/v1/accounts",
                        Map.of(
                                "parentId",
                                expenses,
                                "code",
                                "5000.TRAVEL",
                                "name",
                                "Travel (synthetic)",
                                "kind",
                                "posting",
                                "currency",
                                "COP"),
                        Keys.fresh())
                .expect(201);
        ids.put("customAccount", custom.id());
        api.put("/api/v1/wallets/" + customer.id() + "/holder/document", Map.of("type", "cc", "number", "9990000123"))
                .expect(200);
        api.put("/api/v1/wallets/" + merchant.id() + "/holder/document", Map.of("type", "nit", "number", "999000222-3"))
                .expect(200);
        api.put("/api/v1/wallets/" + spare.id() + "/holder/document", Map.of("type", "pp", "number", "SYNTH00042"))
                .expect(200);
    }

    private void entriesAndHolds(Api api) {
        org.fund(customer, 5_000_000);
        org.fund(merchant, 2_000_000);
        UUID manual = org.entry(org.account("payout_bank"), org.account("capital"), 70_000);
        ids.put("manualEntry", manual);
        Api.Reply reversal = api.post(
                        "/api/v1/entries/" + manual + "/reverse",
                        Map.of("description", "Reversal of a test entry"),
                        Keys.fresh())
                .expect(201);
        ids.put("reversalEntry", reversal.id());
        ids.put("customEntry", org.entry(ids.get("customAccount"), org.account("payout_bank"), 12_345));
        ids.put("activeHold", hold(api, customer, 10_000, 86_400));
        UUID captured = hold(api, customer, 20_000, 86_400);
        api.post(
                        "/api/v1/holds/" + captured + "/capture",
                        Map.of(
                                "amount",
                                15_000,
                                "destinations",
                                List.of(Map.of("accountId", merchant.accountId(), "amount", 15_000))),
                        Keys.fresh())
                .expect(200);
        ids.put("capturedHold", captured);
        UUID released = hold(api, customer, 30_000, 86_400);
        api.post("/api/v1/holds/" + released + "/release", null).expect(200);
        ids.put("releasedHold", released);
        UUID expiring = hold(api, customer, 40_000, 60);
        TestApplication.CLOCK.advance(Duration.ofSeconds(61));
        Jobs.expireHolds();
        ids.put("expiredHold", expiring);
    }

    private static UUID hold(Api api, TestOrg.Wallet wallet, long amount, int expiresIn) {
        return api.post(
                        "/api/v1/holds",
                        Map.of(
                                "accountId",
                                wallet.accountId(),
                                "amount",
                                amount,
                                "currency",
                                "COP",
                                "description",
                                "Test hold of " + amount,
                                "expiresIn",
                                expiresIn),
                        Keys.fresh())
                .expect(201)
                .id();
    }

    private void pricing(Api api) {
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
        Map<String, Object> fee = new HashMap<>();
        fee.put("rate", 1200);
        fee.put("fixedAmount", 30_000);
        api.post("/api/v1/pricing/fee", fee, Keys.fresh()).expect(201);
        api.post("/api/v1/pricing/vat", Map.of("rate", 19_000), Keys.fresh()).expect(201);
        Api.Reply rule = api.post(
                        "/api/v1/pricing/withholdings",
                        Map.of(
                                "tax",
                                "income",
                                "name",
                                "Income tax withholding (example)",
                                "rate",
                                1500,
                                "enabled",
                                true),
                        Keys.fresh())
                .expect(201);
        ids.put("withholdingRule", rule.id());
        api.post("/api/v1/pricing/release", Map.of("delaySeconds", 86_400), Keys.fresh())
                .expect(201);
        Map<String, Object> exception = new HashMap<>();
        exception.put("rate", 900);
        exception.put("fixedAmount", 0);
        api.post("/api/v1/wallets/" + merchant.id() + "/pricing/fee", exception, Keys.fresh())
                .expect(201);
        api.post("/api/v1/wallets/" + merchant.id() + "/pricing/release", Map.of("delaySeconds", 3_600), Keys.fresh())
                .expect(201);
    }

    /** A new mobile key of the wallet, active at the rail; answers its value. */
    public static String mobileKey(Api api, TestOrg.Wallet wallet) {
        String value = Synthetic.mobile();
        Api.Reply key = api.post(
                        "/api/v1/wallets/" + wallet.id() + "/payment-keys",
                        Map.of("type", "mobile", "value", value),
                        Keys.fresh())
                .expect(201);
        if (!"active".equals(key.string("/status"))) {
            throw new AssertionError("The key did not become active: " + key.text());
        }
        return value;
    }

    /** A payment to the key, accepted and settled; answers the ledger's payment. */
    public static UUID pay(Api api, String key, long amount) {
        TestRailDesk.Transfer transfer = TestRailDesk.order(KeyType.MOBILE, key, amount);
        String decision = TestRailDesk.decision(TestRailDesk.deliver(transfer).expect(200));
        if (!decision.equals("ACCP")) {
            throw new AssertionError("The ledger did not accept the payment: " + decision);
        }
        TestRailDesk.settle(transfer).expect(204);
        return paymentOf(api, transfer);
    }

    /** The ledger's payment of a transfer the rail delivered. */
    public static UUID paymentOf(Api api, TestRailDesk.Transfer transfer) {
        for (JsonNode payment :
                api.get("/api/v1/payments?limit=200").expect(200).at("/items")) {
            if (transfer.transactionId()
                    .equals(payment.path("railTransactionId").asString(null))) {
                return UUID.fromString(payment.get("id").asString());
            }
        }
        throw new AssertionError("No payment of transaction " + transfer.transactionId());
    }

    private void payments(Api api) {
        String customerKey = mobileKey(api, customer);
        String merchantKey = mobileKey(api, merchant);
        String spareKey = mobileKey(api, spare);
        values.put("customerKey", customerKey);
        values.put("merchantKey", merchantKey);
        ids.put("customerPayment", pay(api, customerKey, 250_000));
        ids.put("merchantPayment", pay(api, merchantKey, 1_000_000));
        ids.put("returnedPayment", pay(api, customerKey, 95_000));
        api.post(
                        "/api/v1/payments/" + ids.get("returnedPayment") + "/return",
                        Map.of("reason", "requested_by_holder"),
                        Keys.fresh())
                .expect(200);
        Api.Reply refund = api.post(
                        "/api/v1/payments/" + ids.get("merchantPayment") + "/refunds",
                        Map.of("amount", 100_000, "reason", "goods_returned"),
                        Keys.fresh())
                .expect(201);
        ids.put("refund", refund.id());
        TestRailDesk.Transfer failing = TestRailDesk.order(KeyType.MOBILE, customerKey, 33_000);
        TestRailDesk.deliver(failing).expect(200);
        TestRailDesk.reject(failing, StatusReason.MS03).expect(204);
        ids.put("failedPayment", paymentOf(api, failing));
        // Unapplied: accepted while the spare wallet was open, settled after it closed.
        TestRailDesk.Transfer unapplied = TestRailDesk.order(KeyType.MOBILE, spareKey, 44_000);
        TestRailDesk.deliver(unapplied).expect(200);
        api.post("/api/v1/wallets/" + spare.id() + "/close", null).expect(200);
        TestRailDesk.settle(unapplied).expect(204);
        ids.put("unappliedPayment", paymentOf(api, unapplied));
        api.post(
                        "/api/v1/payments/" + ids.get("unappliedPayment") + "/return",
                        Map.of("reason", "wallet_closed"),
                        Keys.fresh())
                .expect(200);
        // Rejected: the closed wallet's key no longer takes payments (AC04).
        TestRailDesk.Transfer rejected = TestRailDesk.order(KeyType.MOBILE, spareKey, 55_000);
        String decision = TestRailDesk.decision(TestRailDesk.deliver(rejected).expect(200));
        if (!decision.startsWith("RJCT")) {
            throw new AssertionError("A payment to a closed wallet was not rejected: " + decision);
        }
        ids.put("rejectedPayment", paymentOf(api, rejected));
        Api.Reply cancelled = api.post(
                        "/api/v1/wallets/" + customer.id() + "/payment-keys",
                        Map.of(
                                "type",
                                "email",
                                "value",
                                "holder-" + UUID.randomUUID().toString().substring(0, 8) + "@example.test"),
                        Keys.fresh())
                .expect(201);
        api.post("/api/v1/wallets/" + customer.id() + "/payment-keys/" + cancelled.id() + "/cancel", null)
                .expect(200);
        ids.put("cancelledKey", cancelled.id());
    }

    private void payouts(Api api) {
        Api.Reply destination = api.post(
                        "/api/v1/wallets/" + merchant.id() + "/payout-destinations",
                        Map.of("bankCode", "9001", "accountType", "savings", "accountNumber", "1234567890"),
                        Keys.fresh())
                .expect(201);
        ids.put("destination", destination.id());
        Api.Reply inactive = api.post(
                        "/api/v1/wallets/" + merchant.id() + "/payout-destinations",
                        Map.of("bankCode", "9002", "accountType", "checking", "accountNumber", "2234567890"),
                        Keys.fresh())
                .expect(201);
        api.post("/api/v1/wallets/" + merchant.id() + "/payout-destinations/" + inactive.id() + "/deactivate", null)
                .expect(200);
        UUID paid = payout(api, 101_000);
        UUID rejected = payout(api, 102_000);
        UUID returned = payout(api, 103_000);
        UUID cancelled = payout(api, 104_000);
        api.post("/api/v1/payouts/" + cancelled + "/cancel", null).expect(200);
        ids.put("paidPayout", paid);
        ids.put("rejectedPayout", rejected);
        ids.put("returnedPayout", returned);
        ids.put("cancelledPayout", cancelled);
        Api.Reply batch = api.post("/api/v1/payouts/batches", null).expect(201);
        ids.put(
                "batch",
                UUID.fromString(
                        batch.string("/items/0/id") != null ? batch.string("/items/0/id") : batch.string("/id")));
        Jobs.exchangeWithTheBank();
        TestBank bank = TestApplication.bean(TestBank.class);
        String participant = TestApplication.bean(TestRail.class).participantOf(org.id);
        TestBank.Uploaded uploaded = bank.uploadsOf(participant).getLast();
        Map<Long, BankMessages.Transaction> byAmount = new HashMap<>();
        uploaded.batch().transactions().forEach(transaction -> byAmount.put(transaction.amount(), transaction));
        bank.report(uploaded.file().messageId(), Map.of(byAmount.get(102_000L).endToEndId(), "AC01"));
        Jobs.exchangeWithTheBank();
        BankMessages.Transaction toReturn = byAmount.get(103_000L);
        bank.returnPaid(
                participant,
                List.of(new BankMessages.Returned(
                        toReturn.instructionId(), toReturn.endToEndId(), toReturn.amount(), "AC04")));
        Jobs.exchangeWithTheBank();
        // A return that arrives before its payout's report waits, and applies once the report comes.
        UUID waited = payout(api, 105_000);
        ids.put("waitedPayout", waited);
        api.post("/api/v1/payouts/batches", null).expect(201);
        Jobs.exchangeWithTheBank();
        TestBank.Uploaded second = bank.uploadsOf(participant).stream()
                .filter(file ->
                        file.batch().transactions().stream().anyMatch(transaction -> transaction.amount() == 105_000L))
                .findFirst()
                .orElseThrow();
        BankMessages.Transaction early = second.batch().transactions().getFirst();
        bank.returnPaid(
                participant,
                List.of(new BankMessages.Returned(early.instructionId(), early.endToEndId(), early.amount(), "MS03")));
        Jobs.exchangeWithTheBank();
        bank.report(second.file().messageId(), Map.of());
        Jobs.exchangeWithTheBank();
    }

    private UUID payout(Api api, long amount) {
        return api.post(
                        "/api/v1/payouts",
                        Map.of("walletId", merchant.id(), "destinationId", ids.get("destination"), "amount", amount),
                        Keys.fresh())
                .expect(201)
                .id();
    }

    private void webhooks(Api api) {
        receiver.failNext(1);
        Api.Reply webhook = api.post(
                        "/api/v1/webhooks",
                        Map.of(
                                "url",
                                receiver.url(),
                                "description",
                                "Synthetic receiver of the tests",
                                "eventTypes",
                                List.of("payment.completed", "payout.paid")),
                        Keys.fresh())
                .expect(201);
        ids.put("webhook", webhook.id());
        pay(api, values.get("customerKey"), 61_000);
        TestEvents.publish();
        Jobs.sendWebhooks();
        TestApplication.CLOCK.advance(Duration.ofSeconds(6));
        Jobs.sendWebhooks();
        JsonNode deliveries = api.get("/api/v1/webhooks/" + webhook.id() + "/deliveries")
                .expect(200)
                .at("/items");
        ids.put("delivery", UUID.fromString(deliveries.get(0).get("id").asString()));
    }

    private void reconciliation(Api api) {
        TestEvents.publish();
        String participant = TestApplication.bean(TestRail.class).participantOf(org.id);
        SettlementDay day = SettlementDay.of(participant);
        day.omitFirstTransfer();
        day.addPhantom(77_000);
        day.publish();
        api.post("/api/v1/reconciliation/mailbox/read", null).expect(200);
        TestEvents.publish();
        TestApplication.CLOCK.advance(Duration.ofSeconds(6));
        Jobs.reconcile();
        List<UUID> open = new ArrayList<>();
        for (JsonNode difference : api.get("/api/v1/reconciliation/differences?status=open")
                .expect(200)
                .at("/items")) {
            open.add(UUID.fromString(difference.get("id").asString()));
        }
        if (open.size() < 2) {
            throw new AssertionError("The scenario's file opened " + open.size() + " differences, two were put");
        }
        Api.Reply approved = operator.post(
                        "/api/v1/reconciliation/differences/" + open.get(0) + "/adjustments",
                        Map.of("note", "Adjust the synthetic difference"),
                        Keys.fresh())
                .expect(201);
        admin.post(
                        "/api/v1/reconciliation/adjustments/" + approved.id() + "/approve",
                        Map.of("note", "Approved"),
                        Keys.fresh())
                .expect(200);
        Api.Reply rejected = operator.post(
                        "/api/v1/reconciliation/differences/" + open.get(1) + "/adjustments",
                        Map.of("note", "Adjust the other synthetic difference"),
                        Keys.fresh())
                .expect(201);
        admin.post(
                        "/api/v1/reconciliation/adjustments/" + rejected.id() + "/reject",
                        Map.of("note", "Not this way"),
                        Keys.fresh())
                .expect(200);
        Api.Reply pending = operator.post(
                        "/api/v1/reconciliation/differences/" + open.get(1) + "/adjustments",
                        Map.of("note", "Adjust it again"),
                        Keys.fresh())
                .expect(201);
        ids.put("approvedResolution", approved.id());
        ids.put("rejectedResolution", rejected.id());
        ids.put("pendingResolution", pending.id());
        ids.put("difference", open.get(1));
        ids.put(
                "settlementFile",
                TestApplication.jdbc()
                        .sql(
                                "SELECT id FROM reconciliation.files WHERE organization_id = :org ORDER BY received_at LIMIT 1")
                        .param("org", org.id)
                        .query(UUID.class)
                        .single());
        TestEvents.publish();
    }
}
