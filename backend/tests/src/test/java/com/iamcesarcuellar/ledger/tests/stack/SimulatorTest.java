package com.iamcesarcuellar.ledger.tests.stack;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.common.privacy.Masks;
import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Await;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.Stack;
import com.iamcesarcuellar.ledger.testing.StackScenario;
import com.iamcesarcuellar.ledger.testing.Synthetic;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import com.iamcesarcuellar.ledger.testing.TestRun;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * The simulated rail and bank as a service of their own (ADR 143): their own answers when asked for what they do not
 * have, faults that copy a file, and the races that the tests' application cannot run because it has no simulator: the
 * bank closing its day while files arrive, the rail closing its settlement day while transfers settle, and the sweep of
 * transfers past their deadline against a delivery that arrives at it.
 */
@Tag("stack")
class SimulatorTest {

    /** Each answer the simulator gives about what it does not have, or refuses, is one of its documented problems. */
    @Test
    void theSimulatorsOwnAnswersAreItsDocumentedProblems() {
        String nowhere = UUID.randomUUID().toString();
        Map<String, Api.Reply> replies = new java.util.LinkedHashMap<>();
        replies.put("bank-account-not-found", Stack.simulator("GET", "/api/v1/bank/accounts/999999", null));
        replies.put("bank-file-not-found", Stack.simulator("GET", "/api/v1/bank/files/" + nowhere + "/content", null));
        replies.put("bank-batch-not-found", Stack.simulator("GET", "/api/v1/bank/batches/" + nowhere, null));
        replies.put(
                "bank-fault-not-found",
                Stack.simulator("PUT", "/api/v1/bank/faults/no_such_fault", Map.of("mode", "next")));
        replies.put(
                "rail-participant-not-found",
                Stack.simulator(
                        "PUT",
                        "/api/v1/settlement/requests/999999",
                        Map.of("omitted", 1, "phantom", 0, "altered", 0, "duplicate", 0, "late", 0)));
        replies.put("rail-transfer-not-found", Stack.simulator("GET", "/api/v1/transfers/" + nowhere, null));
        replies.put(
                "rail-fault-not-found", Stack.simulator("PUT", "/api/v1/faults/no_such_fault", Map.of("mode", "next")));
        replies.put("rail-file-not-found", Stack.simulator("GET", "/api/v1/settlement/files/" + nowhere, null));
        replies.put(
                "rail-mailbox-fault-not-found",
                Stack.simulator("PUT", "/api/v1/settlement/faults/no_such_fault", Map.of("mode", "on")));
        replies.put(
                "webhook-receiver-not-found",
                Stack.simulator("PUT", "/api/v1/webhook-receivers/no-such-receiver/faults", Map.of("failNext", 1)));
        replies.put(
                "rail-key-not-resolved",
                Stack.simulator("GET", "/api/v1/directory/resolve?type=mobile&value=3999999999", null));
        replies.put(
                "rail-qr-code-invalid",
                Stack.simulator(
                        "POST",
                        "/api/v1/transfers",
                        Map.of(
                                "qr",
                                "not a code of the rail",
                                "amount",
                                100_000,
                                "payerName",
                                "Synthetic payer",
                                "payerAccount",
                                StackScenario.accountNumber())));
        String reference = "REF-" + UUID.randomUUID().toString().substring(0, 12);
        TestOrg organization = TestOrg.create();
        String key = StackScenario.mobileKey(organization.api(), FlowsTest.merchant(organization));
        String participant = StackScenario.participant(organization.id);
        Stack.simulator(
                        "POST",
                        "/api/v1/bank/deposits",
                        Map.of("participantId", participant, "amount", 100_000, "reference", reference))
                .expect(201);
        replies.put(
                "bank-deposit-reference-reused",
                Stack.simulator(
                        "POST",
                        "/api/v1/bank/deposits",
                        Map.of("participantId", participant, "amount", 200_000, "reference", reference)));
        replies.put(
                "bank-file-invalid",
                StackScenario.signed(
                        participant,
                        "/bank/v1/files",
                        "<Document>not a batch</Document>".getBytes(StandardCharsets.UTF_8),
                        "application/xml"));
        replies.put(
                "rail-message-invalid",
                StackScenario.signed(
                        participant,
                        "/rail/v1/returns",
                        "<Document>not a return</Document>".getBytes(StandardCharsets.UTF_8),
                        "application/xml"));
        replies.put(
                "rail-signature-invalid",
                Stack.simulatorSigned(
                        "/rail/v1/returns",
                        "<Document/>".getBytes(StandardCharsets.UTF_8),
                        "application/xml",
                        Map.of()));
        // The merchant's key, which the ledger registered for its wallet, asked for again for another of the
        // participant's accounts.
        replies.put(
                "rail-key-taken",
                StackScenario.signed(
                        participant,
                        "/rail/v1/keys",
                        Api.JSON.writeValueAsBytes(Map.of(
                                "type",
                                "mobile",
                                "value",
                                key,
                                "accountReference",
                                "another-account-" + reference,
                                "holderName",
                                "Synthetic holder",
                                "merchant",
                                false)),
                        "application/json"));
        String endToEnd = "E2E"
                + UUID.randomUUID().toString().replace("-", "").substring(0, 24).toUpperCase(Locale.ROOT);
        Map<String, Object> order = new HashMap<>(Map.of(
                "key",
                Map.of("type", "mobile", "value", key),
                "amount",
                100_000,
                "payerName",
                "Synthetic payer",
                "payerAccount",
                StackScenario.accountNumber(),
                "endToEndId",
                endToEnd));
        Stack.simulator("POST", "/api/v1/transfers", order).expect(201);
        order.put("amount", 100_001);
        replies.put("rail-end-to-end-id-reused", Stack.simulator("POST", "/api/v1/transfers", order));

        List<String> wrong = new ArrayList<>();
        replies.forEach((expected, reply) -> {
            if (reply.status() < 400 || reply.status() >= 500 || !expected.equals(reply.problem())) {
                wrong.add(expected + " → " + reply.status() + " " + reply.text());
            }
        });
        assertThat(wrong).as("answers that are not the expected problem").isEmpty();
    }

    /** The simulator's webhook receiver answers 404 to a name it does not have and 400 to a delivery without its headers. */
    @Test
    void theWebhookReceiverRefusesAnUnknownNameAndADeliveryWithoutItsHeaders() {
        Api.Reply unknown = Stack.receiver("no-such-receiver", "{}".getBytes(StandardCharsets.UTF_8));
        assertThat(unknown.status()).as(unknown.text()).isEqualTo(404);
        String name = "bare-" + UUID.randomUUID().toString().substring(0, 8);
        Stack.simulator("PUT", "/api/v1/webhook-receivers/" + name, Map.of("secret", "a-synthetic-secret-of-a-test"))
                .expect(200);
        Api.Reply bare = Stack.receiver(name, "{}".getBytes(StandardCharsets.UTF_8));
        assertThat(bare.status()).as(bare.text()).isEqualTo(400);
        JsonNode kept = Stack.simulator("GET", "/api/v1/webhook-receivers/received?receiver=" + name, null)
                .expect(200)
                .at("/items/0");
        assertThat(kept.path("answeredStatus").asInt()).isEqualTo(400);
    }

    /**
     * With the mailbox's repeated-file fault on, every file of a participant is delivered twice: the ledger keeps the
     * second copy as a repetition, and the day is reconciled once.
     */
    @Test
    void aSettlementFileRepeatedEveryTimeIsReconciledOnce() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String key = StackScenario.mobileKey(api, FlowsTest.merchant(organization));
        StackScenario.pay(api, key, 120_000);
        Stack.simulator("PUT", "/api/v1/settlement/faults/repeated_file", Map.of("mode", "on"))
                .expect(200);
        try {
            StackScenario.closeRailDay();
            StackScenario.reconciled(api, 1);
            Await.until("the copy read from the mailbox", StackScenario.WAIT, () -> {
                api.post("/api/v1/reconciliation/mailbox/read", null).expect(200);
                return Stack.jdbc()
                                .sql("""
                                SELECT count(*) FROM reconciliation.receipts
                                WHERE organization_id = :org AND outcome = 'repeated'""")
                                .param("org", organization.id)
                                .query(Long.class)
                                .single()
                        > 0;
            });
        } finally {
            Stack.simulator("PUT", "/api/v1/settlement/faults/repeated_file", Map.of("mode", "off"))
                    .expect(200);
        }
        assertThat(api.get("/api/v1/reconciliation/settlement-files?limit=50")
                        .expect(200)
                        .at("/items")
                        .size())
                .isEqualTo(1);
        StackScenario.invariantsHold(organization.id);
    }

    /** A batch's file sent again with the same message and other content is a conflict at the bank, and changes nothing. */
    @Test
    void aBatchFileWithTheMessageOfAnotherIsAConflictAtTheBank() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        SentBatch sent = sentBatch(organization, api);
        byte[] file = organization
                .owner()
                .get("/api/v1/payouts/batches/" + sent.batch() + "/file")
                .expect(200)
                .bytes();
        String text = new String(file, StandardCharsets.UTF_8);
        assertThat(text).contains("Synthetic holder");
        // Still a file the bank reads, with the same message: only a creditor's name differs.
        byte[] other = text.replaceFirst("Synthetic holder", "Synthetic holdr").getBytes(StandardCharsets.UTF_8);
        Api.Reply again = StackScenario.signed(sent.participant(), "/bank/v1/files", file, "application/xml");
        assertThat(again.status()).as("the same file again: " + again.text()).isIn(200, 201);
        Api.Reply conflict = StackScenario.signed(sent.participant(), "/bank/v1/files", other, "application/xml");
        assertThat(conflict.status()).as(conflict.text()).isEqualTo(409);
        assertThat(conflict.problem()).isEqualTo("bank-file-conflict");
        StackScenario.closeBankDay();
        Await.until(
                "the payout paid",
                StackScenario.WAIT,
                () -> "paid".equals(StackScenario.payoutStatus(api, sent.payout())));
        StackScenario.invariantsHold(organization.id);
    }

    /** A status report the bank publishes twice has one effect: the payout is paid once, and the copy changes nothing. */
    @Test
    void aReportTheBankPublishesTwiceHasOneEffect() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        SentBatch sent = sentBatch(organization, api);
        UUID payout = sent.payout();
        Stack.simulator("PUT", "/api/v1/bank/faults/duplicate_report", Map.of("mode", "next"))
                .expect(200);
        StackScenario.closeBankDay();
        Await.until(
                "the payout paid", StackScenario.WAIT, () -> "paid".equals(StackScenario.payoutStatus(api, payout)));
        Await.until(
                "the bank's two reports taken",
                StackScenario.WAIT,
                () -> Stack.jdbc()
                                .sql("""
                        SELECT count(*) FROM payouts.bank_files WHERE organization_id = :org""")
                                .param("org", organization.id)
                                .query(Long.class)
                                .single()
                        >= 2);
        assertThat(Stack.jdbc()
                        .sql("""
                        SELECT count(*) FROM ledger.entries WHERE organization_id = :org AND kind = 'payout_settlement'""")
                        .param("org", organization.id)
                        .query(Long.class)
                        .single())
                .as("one settlement entry")
                .isEqualTo(1);
        StackScenario.invariantsHold(organization.id);
    }

    /**
     * The bank closes its day again and again while batches are cut and their files are sent: each payout is answered
     * once, paid, and each batch is answered by one close.
     */
    @Test
    void theBankClosingItsDayWhileFilesArriveAnswersEachPayoutOnce() throws Exception {
        List<TestOrg> organizations = new ArrayList<>();
        List<Map.Entry<Api, UUID>> payouts = new ArrayList<>();
        for (int index = 0; index < 3; index++) {
            TestOrg organization = TestOrg.create();
            Api api = organization.api();
            TestOrg.Wallet merchant = FlowsTest.merchant(organization);
            StackScenario.mobileKey(api, merchant);
            StackScenario.deposit(StackScenario.participant(organization.id), 50_000_000);
            organization.fund(merchant, 20_000_000);
            for (int payout = 0; payout < 4; payout++) {
                payouts.add(Map.entry(api, StackScenario.payout(api, merchant, 200_000 + payout)));
            }
            organizations.add(organization);
        }
        AtomicBoolean closing = new AtomicBoolean(true);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<Integer> closes = pool.submit(() -> {
                int count = 0;
                while (closing.get()) {
                    StackScenario.closeBankDay();
                    count++;
                }
                return count;
            });
            for (TestOrg organization : organizations) {
                organization.api().post("/api/v1/payouts/batches", null).expect(201);
            }
            Await.until(
                    "every payout answered",
                    StackScenario.WAIT,
                    () -> payouts.stream()
                            .allMatch(payout ->
                                    "paid".equals(StackScenario.payoutStatus(payout.getKey(), payout.getValue()))));
            closing.set(false);
            assertThat(closes.get()).as("closes made while the files arrived").isPositive();
        }
        for (TestOrg organization : organizations) {
            assertThat(Stack.jdbc()
                            .sql("""
                            SELECT count(*) FROM ledger.entries WHERE organization_id = :org AND kind = 'payout_settlement'""")
                            .param("org", organization.id)
                            .query(Long.class)
                            .single())
                    .as("one entry per payout paid")
                    .isEqualTo(4);
            StackScenario.invariantsHold(organization.id);
        }
    }

    /**
     * The rail closes its settlement day while transfers settle: each settled transfer is in exactly one settlement file
     * line, and once a later day has brought what came late, the organization's files reconcile with no difference.
     */
    @Test
    void theRailClosingItsDayWhileTransfersSettlePutsEachInOneFile() throws Exception {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String key = StackScenario.mobileKey(api, FlowsTest.merchant(organization));
        String participant = StackScenario.participant(organization.id);
        int transfers = TestRun.scaled(20, 60);
        List<String> sent = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(6)) {
            List<Future<String>> orders = new ArrayList<>();
            List<Future<?>> closes = new ArrayList<>();
            for (int index = 0; index < transfers; index++) {
                long amount = 100_000L + index;
                orders.add(pool.submit(
                        () -> StackScenario.send(key, amount).path("id").asString()));
                if (index % 5 == 2) {
                    closes.add(pool.submit(StackScenario::closeRailDay));
                }
            }
            for (Future<String> order : orders) {
                sent.add(order.get());
            }
            // A close that failed fails the test, rather than being lost with its future.
            for (Future<?> close : closes) {
                close.get();
            }
        }
        sent.forEach(StackScenario::transferEnded);
        StackScenario.closeRailDay();
        Map<String, Integer> lines = new HashMap<>();
        for (JsonNode file : Stack.simulator(
                        "GET", "/api/v1/settlement/files?limit=200&participantId=" + participant, null)
                .expect(200)
                .at("/items")) {
            for (JsonNode line : Stack.simulator(
                            "GET", "/api/v1/settlement/files/" + file.path("id").asString(), null)
                    .expect(200)
                    .at("/lines")) {
                if (!line.path("copy").asBoolean(false)) {
                    lines.merge(line.path("reference").asString(), 1, Integer::sum);
                }
            }
        }
        for (String transfer : sent) {
            JsonNode ended = Stack.simulator("GET", "/api/v1/transfers/" + transfer, null)
                    .expect(200)
                    .json();
            if ("settled".equals(ended.path("status").asString(null))) {
                assertThat(lines.getOrDefault(transfer, 0))
                        .as("the lines of settled transfer " + transfer)
                        .isEqualTo(1);
            }
        }
        int files = Stack.simulator("GET", "/api/v1/settlement/files?limit=200&participantId=" + participant, null)
                .expect(200)
                .at("/items")
                .size();
        StackScenario.reconciled(api, files);
        Await.until(
                "no difference left open",
                StackScenario.WAIT,
                () -> api.get("/api/v1/reconciliation/differences?status=open")
                        .expect(200)
                        .at("/items")
                        .isEmpty());
        StackScenario.invariantsHold(organization.id);
    }

    /**
     * Deliveries of the rail that arrive at a transfer's deadline, while its sweep may end it for time: each transfer
     * ends once, and the ledger's payment says the same as the rail (completed when settled, failed otherwise).
     */
    @Test
    void theSweepAndADeliveryAtTheDeadlineEndATransferOnce() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String key = StackScenario.mobileKey(api, FlowsTest.merchant(organization));
        for (int seconds : new int[] {7, 8, 9}) {
            Stack.simulator("PUT", "/api/v1/faults/slow_delivery", Map.of("mode", "next", "seconds", seconds))
                    .expect(200);
            JsonNode transfer = StackScenario.transferEnded(
                    StackScenario.send(key, 110_000 + seconds).path("id").asString());
            JsonNode payment = Await.value("the ledger's payment ending", StackScenario.WAIT, () -> {
                for (JsonNode item :
                        api.get("/api/v1/payments?limit=200").expect(200).at("/items")) {
                    if (transfer.path("id")
                                    .asString()
                                    .equals(item.path("railTransactionId").asString(null))
                            && !"accepted".equals(item.path("status").asString(null))) {
                        return item;
                    }
                }
                // A delivery that never reached the ledger leaves no payment: nothing to compare.
                return "rejected".equals(transfer.path("status").asString(null))
                                && transfer.path("deliveredAt").isNull()
                        ? Api.JSON.createObjectNode()
                        : null;
            });
            if (payment.has("status")) {
                assertThat(payment.path("status").asString())
                        .as("slow by " + seconds + " s: " + transfer)
                        .isEqualTo("settled".equals(transfer.path("status").asString()) ? "completed" : "failed");
            }
        }
        Stack.simulator("PUT", "/api/v1/faults/slow_delivery", Map.of("mode", "off"))
                .expect(200);
        StackScenario.invariantsHold(organization.id);
    }

    /**
     * The simulator's own API, which the panel's console reads through the web server, shows people's documents and
     * accounts masked (ADR 180): a document key in its directory and in a resolution, a transfer's key and payer, and the
     * holders of a batch the bank received; and it serves no file the bank received, which carries them whole.
     */
    @Test
    void theSimulatorShowsDocumentsAndAccountsMaskedAndServesNoFileTheBankReceived() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet customer = organization.wallet("customer");
        String document = Synthetic.document();
        api.put("/api/v1/wallets/" + customer.id() + "/holder/document", Map.of("type", "cc", "number", document))
                .expect(200);
        Api.Reply key = api.post(
                        "/api/v1/wallets/" + customer.id() + "/payment-keys", Map.of("type", "document"), Keys.fresh())
                .expect(201);
        assertThat(key.string("/status")).as("the key, registered at the rail").isEqualTo("active");
        String participant = StackScenario.participant(organization.id);
        List<String> shown = new ArrayList<>();
        shown.add(Stack.simulator("GET", "/api/v1/directory?participantId=" + participant, null)
                .expect(200)
                .text());
        Api.Reply resolved = Stack.simulator("GET", "/api/v1/directory/resolve?type=document&value=" + document, null)
                .expect(200);
        shown.add(resolved.text());

        String payerAccount = StackScenario.accountNumber();
        Map<String, Object> order = new HashMap<>();
        order.put("key", Map.of("type", "document", "value", document));
        order.put("amount", 50_000);
        order.put("payerName", "Synthetic payer");
        order.put("payerAccount", payerAccount);
        order.put(
                "endToEndId",
                "E2E"
                        + UUID.randomUUID()
                                .toString()
                                .replace("-", "")
                                .substring(0, 24)
                                .toUpperCase(Locale.ROOT));
        Api.Reply sent = Stack.simulator("POST", "/api/v1/transfers", order).expect(201);
        shown.add(sent.text());
        String transfer = sent.string("/id");
        JsonNode ended = StackScenario.transferEnded(transfer);
        assertThat(ended.path("status").asString(null)).as(ended.toString()).isEqualTo("settled");
        shown.add(ended.toString());
        shown.add(Stack.simulator("GET", "/api/v1/transfers?participantId=" + participant, null)
                .expect(200)
                .text());
        JsonNode payment = StackScenario.paymentOf(api, transfer);
        assertThat(payment.at("/payer/account").asString(null)).isEqualTo(Masks.masked(payerAccount));
        assertThat(payment.at("/key/value").asString(null)).isEqualTo(Masks.masked(document));
        shown.add(payment.toString());

        SentBatch batch = sentBatch(organization, api);
        Map<String, Object> destination =
                Stack.jdbc().sql("""
                        SELECT d.account_number, d.holder_document_number FROM payouts.payouts p
                        JOIN payouts.destinations d ON d.id = p.destination_id WHERE p.id = :payout""").param("payout", batch.payout()).query().singleRow();
        String account = (String) destination.get("account_number");
        String holder = (String) destination.get("holder_document_number");
        JsonNode received = Stack.simulator("GET", "/api/v1/bank/batches?participantId=" + participant, null)
                .expect(200)
                .at("/items/0");
        Api.Reply atTheBank = Stack.simulator(
                        "GET", "/api/v1/bank/batches/" + received.path("id").asString(), null)
                .expect(200);
        assertThat(atTheBank.at("/transactions/0/accountNumber").asString(null)).isEqualTo(Masks.masked(account));
        assertThat(atTheBank.at("/transactions/0/creditorId").asString(null)).isEqualTo(Masks.masked(holder));
        shown.add(atTheBank.text());
        List<String> files = new ArrayList<>();
        for (JsonNode file : Stack.simulator("GET", "/api/v1/bank/files?participantId=" + participant, null)
                .expect(200)
                .at("/items")) {
            if ("received".equals(file.path("direction").asString(null))) {
                Api.Reply content = Stack.simulator(
                        "GET", "/api/v1/bank/files/" + file.path("id").asString() + "/content", null);
                assertThat(content.status()).as(content.text()).isEqualTo(404);
                assertThat(content.problem()).isEqualTo("bank-file-not-found");
                files.add(file.path("id").asString());
            }
        }
        assertThat(files).as("the batch file the bank received").hasSize(1);

        assertThat(shown)
                .allSatisfy(answer -> assertThat(answer)
                        .doesNotContain(document)
                        .doesNotContain(payerAccount)
                        .doesNotContain(account)
                        .doesNotContain(holder));
        assertThat(String.join(" ", shown))
                .contains(Masks.masked(document))
                .contains(Masks.masked(payerAccount))
                .contains(Masks.masked(account));
        StackScenario.invariantsHold(organization.id);
    }

    /** A payout of COP 3,000.00 in a batch the worker has sent to the bank, which has not answered it yet. */
    record SentBatch(String participant, UUID payout, String batch) {}

    private static SentBatch sentBatch(TestOrg organization, Api api) {
        TestOrg.Wallet merchant = FlowsTest.merchant(organization);
        StackScenario.mobileKey(api, merchant);
        String participant = StackScenario.participant(organization.id);
        organization.fund(merchant, 2_000_000);
        StackScenario.deposit(participant, 10_000_000);
        UUID payout = StackScenario.payout(api, merchant, 300_000);
        api.post("/api/v1/payouts/batches", null).expect(201);
        Await.until("the batch sent", StackScenario.WAIT, () -> "sent".equals(StackScenario.payoutStatus(api, payout)));
        return new SentBatch(
                participant,
                payout,
                api.get("/api/v1/payouts/" + payout).expect(200).string("/batchId"));
    }
}
