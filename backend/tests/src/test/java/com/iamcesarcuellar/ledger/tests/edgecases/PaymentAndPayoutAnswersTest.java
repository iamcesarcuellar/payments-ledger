package com.iamcesarcuellar.ledger.tests.edgecases;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.payments.KeyType;
import com.iamcesarcuellar.ledger.payments.StatusReason;
import com.iamcesarcuellar.ledger.simulator.bank.BankMessages;
import com.iamcesarcuellar.ledger.simulator.messages.Messages;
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
import com.iamcesarcuellar.ledger.testing.TestRailDesk;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * The answers of payments, payment keys, payouts and refunds, each asked for through the API: what the
 * ledger refuses, with its status, its problem type and its members, and with nothing written; what it
 * does when the rail or the bank fails, answers late or sends what the ledger cannot apply; and how the
 * lists of payments and payouts filter and page.
 */
@Tag("edge-cases")
class PaymentAndPayoutAnswersTest {

    /** The largest instant payment, in minor units of COP: COP 12,110,000. */
    private static final long LARGEST_PAYMENT = 1_211_000_000L;
    /** The smallest payout, in minor units of COP: COP 1,000. */
    private static final long SMALLEST_PAYOUT = 100_000L;
    /** The largest payout, in minor units of COP: COP 50,000,000. */
    private static final long LARGEST_PAYOUT = 5_000_000_000L;

    // Payments and keys

    @Test
    void aQrCodeForAnAmountOutsideTheInstantPaymentLimitsIsRefused() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("merchant");
        String qr = qrOf(wallet, activeKey(api, wallet).id());
        for (long amount : new long[] {0, -100, LARGEST_PAYMENT + 1}) {
            Api.Reply refused = expectProblem(api.get(qr + "?amount=" + amount), 422, "payment-amount-out-of-range");
            assertThat(refused.number("/minimum")).isEqualTo(1);
            assertThat(refused.number("/maximum")).isEqualTo(LARGEST_PAYMENT);
            assertThat(refused.string("/pointer")).isEqualTo("#/amount");
        }
        assertThat(api.get(qr + "?amount=1").expect(200).number("/amount")).isEqualTo(1);
        assertThat(api.get(qr + "?amount=" + LARGEST_PAYMENT).expect(200).number("/amount"))
                .isEqualTo(LARGEST_PAYMENT);
    }

    /** A dynamic code carries its reference, one of its own when none is given; a static code carries none. */
    @Test
    void aDynamicQrCodeWithoutAReferenceGetsOneOfItsOwnAndAStaticCodeCarriesNone() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("merchant");
        Api.Reply key = activeKey(api, wallet);
        String qr = qrOf(wallet, key.id());
        Api.Reply dynamic = api.get(qr + "?amount=50000").expect(200);
        String reference = dynamic.string("/reference");
        assertThat(dynamic.string("/kind")).isEqualTo("dynamic");
        assertThat(dynamic.number("/amount")).isEqualTo(50_000);
        assertThat(dynamic.string("/keyId")).isEqualTo(key.id().toString());
        assertThat(reference).matches("QR-[A-Z2-9]{8}");
        assertThat(dynamic.string("/content")).startsWith("000201010212").contains(reference);
        assertThat(api.get(qr + "?amount=50000").expect(200).string("/reference"))
                .as("each code has its own")
                .matches("QR-[A-Z2-9]{8}")
                .isNotEqualTo(reference);
        assertThat(api.get(qr + "?amount=50000&reference=INV-2026-0042")
                        .expect(200)
                        .string("/reference"))
                .isEqualTo("INV-2026-0042");
        Api.Reply plain = api.get(qr).expect(200);
        assertThat(plain.string("/kind")).isEqualTo("static");
        assertThat(plain.string("/amount")).isNull();
        assertThat(plain.string("/reference")).isNull();
        assertThat(plain.string("/content")).startsWith("000201010211");
        Api.Reply alone = expectProblem(api.get(qr + "?reference=INV-2026-0043"), 400, "invalid-parameter");
        assertThat(alone.string("/parameter"))
                .as("only a dynamic code carries one")
                .isEqualTo("reference");
    }

    @Test
    void aDocumentKeyWaitsForTheHoldersDocumentAndAMerchantCodeIsForMerchantsOnly() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet customer = organization.wallet("customer");
        Footprint before = Footprint.of(organization.id);
        Api.Reply noDocument = expectProblem(registerKey(api, customer, "document", null), 422, "key-type-not-allowed");
        assertThat(noDocument.string("/reason")).isEqualTo("no_document");
        assertThat(noDocument.string("/keyType")).isEqualTo("document");
        assertThat(noDocument.string("/pointer")).isEqualTo("#/type");
        Api.Reply notMerchant =
                expectProblem(registerKey(api, customer, "merchant_code", null), 422, "key-type-not-allowed");
        assertThat(notMerchant.string("/reason")).isEqualTo("not_a_merchant");
        assertThat(notMerchant.string("/keyType")).isEqualTo("merchant_code");
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        assertThat(api.get(keysOf(customer)).expect(200).at("/items").size())
                .as("no key written")
                .isZero();
        // Once its holder has a document, the wallet's document key takes the document's number.
        String number = documentNumber();
        api.put(documentOf(customer), Map.of("type", "cc", "number", number)).expect(200);
        Api.Reply document = registerKey(api, customer, "document", null).expect(201);
        assertThat(document.string("/status")).isEqualTo("active");
        assertThat(document.string("/value")).isEqualTo(number);
        assertThat(registerKey(api, organization.wallet("merchant"), "merchant_code", null)
                        .expect(201)
                        .string("/value"))
                .as("a merchant code of ten digits")
                .matches("[1-9][0-9]{9}");
    }

    @Test
    void aMobileOrEmailKeyWhoseValueIsNoneOfThemIsRefused() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        Footprint before = Footprint.of(organization.id);
        for (String mobile : List.of("2123456789", "312345678", "31234567890", "a phone", "")) {
            Api.Reply refused = expectProblem(registerKey(api, wallet, "mobile", mobile), 422, "key-value-invalid");
            assertThat(refused.string("/keyType")).isEqualTo("mobile");
            assertThat(refused.string("/pointer")).isEqualTo("#/value");
        }
        for (String email :
                List.of("holder-without-at.example.test", "holder@nowhere", "a".repeat(60) + "@example.test")) {
            Api.Reply refused = expectProblem(registerKey(api, wallet, "email", email), 422, "key-value-invalid");
            assertThat(refused.string("/keyType")).isEqualTo("email");
        }
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        assertThat(api.get(keysOf(wallet)).expect(200).at("/items").size())
                .as("no key written")
                .isZero();
        // A number as people write it, with the country's prefix, spaces and hyphens, keeps its ten digits.
        String mobile = mobileNumber();
        String written = "+57 " + mobile.substring(0, 3) + " " + mobile.substring(3, 6) + "-" + mobile.substring(6);
        assertThat(registerKey(api, wallet, "mobile", written).expect(201).string("/value"))
                .isEqualTo(mobile);
    }

    @Test
    void aClosedWalletOrAWalletInDollarsTakesNoKeys() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID dollars = dollarWallet(api);
        TestOrg.Wallet closed = organization.wallet("customer");
        assertThat(api.post("/api/v1/wallets/" + closed.id() + "/close", null)
                        .expect(200)
                        .string("/status"))
                .isEqualTo("closed");
        Footprint before = Footprint.of(organization.id);
        String mobile = mobileNumber();
        Api.Reply currency = expectProblem(
                api.post(
                        "/api/v1/wallets/" + dollars + "/payment-keys",
                        Map.of("type", "mobile", "value", mobile),
                        Keys.fresh()),
                422,
                "wallet-takes-no-keys");
        assertThat(currency.string("/reason")).isEqualTo("currency");
        assertThat(currency.string("/walletId")).isEqualTo(dollars.toString());
        Api.Reply shut = expectProblem(registerKey(api, closed, "mobile", mobile), 422, "wallet-takes-no-keys");
        assertThat(shut.string("/reason")).isEqualTo("closed");
        assertThat(shut.string("/walletId")).isEqualTo(closed.id().toString());
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        assertThat(TestApplication.bean(TestRail.class).calls())
                .as("the rail was never asked")
                .noneMatch(call -> call.contains(mobile));
    }

    /** The rail does not answer a registration: the ledger asks it to forget the key, and refuses the key. */
    @Test
    void aKeyTheRailDidNotRegisterInTimeIsRefusedAndLeftOutOfTheRailsDirectory() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        activeKey(api, wallet);
        TestRail rail = TestApplication.bean(TestRail.class);
        rail.nextKeys(participantOf(organization), TestRail.Script.NO_ANSWER);
        String mobile = mobileNumber();
        Footprint before = Footprint.of(organization.id);
        expectProblem(registerKey(api, wallet, "mobile", mobile), 503, "rail-unavailable");
        JsonNode refused = keyWithValue(api, wallet, mobile);
        assertThat(refused.get("status").asString()).isEqualTo("refused");
        assertThat(refused.get("refusal").asString()).isEqualTo("no_answer");
        assertThat(rail.resolve(KeyType.MOBILE, mobile))
                .as("nothing stays at the rail")
                .isEmpty();
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        // Nothing was left half-done: once the rail answers, the same number registers.
        assertThat(registerKey(api, wallet, "mobile", mobile).expect(201).string("/status"))
                .isEqualTo("active");
    }

    /**
     * A key whose registration and whose undoing both got no answer stays pending: another request for it is in
     * progress, and so is the same request retried after the minute a retry may take.
     */
    @Test
    void aKeyStillWaitingForTheRailIsInProgressForAnotherRequestAndForALateRetry() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        activeKey(api, wallet);
        TestApplication.bean(TestRail.class)
                .nextKeys(participantOf(organization), TestRail.Script.NO_ANSWER, TestRail.Script.NO_ANSWER);
        String mobile = mobileNumber();
        String request = Keys.fresh();
        Footprint before = Footprint.of(organization.id);
        expectProblem(registerKey(api, wallet, "mobile", mobile, request), 503, "rail-unavailable");
        JsonNode pending = keyWithValue(api, wallet, mobile);
        assertThat(pending.get("status").asString()).isEqualTo("pending");
        Api.Reply another =
                expectProblem(registerKey(api, wallet, "mobile", mobile), 409, "key-registration-in-progress");
        assertThat(another.string("/keyId")).isEqualTo(pending.get("id").asString());
        TestApplication.CLOCK.advance(Duration.ofSeconds(61));
        Api.Reply retried =
                expectProblem(registerKey(api, wallet, "mobile", mobile, request), 409, "key-registration-in-progress");
        assertThat(retried.string("/keyId")).isEqualTo(pending.get("id").asString());
        assertThat(keyStatus(api, wallet, mobile)).isEqualTo("pending");
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
    }

    @Test
    void onlyAnActiveKeyIsCancelledOrShownInAQrCode() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        UUID cancelled = activeKey(api, wallet).id();
        String cancel = keysOf(wallet) + "/" + cancelled + "/cancel";
        assertThat(api.post(cancel, null).expect(200).string("/status")).isEqualTo("cancelled");
        assertThat(api.post(cancel, null).expect(200).string("/status"))
                .as("a cancelled key is answered as it is")
                .isEqualTo("cancelled");
        Api.Reply cancelledCode = expectProblem(api.get(qrOf(wallet, cancelled)), 409, "key-not-active");
        assertThat(cancelledCode.string("/keyStatus")).isEqualTo("cancelled");
        assertThat(cancelledCode.string("/keyId")).isEqualTo(cancelled.toString());
        TestApplication.bean(TestRail.class).nextKeys(participantOf(organization), TestRail.Script.NO_ANSWER);
        String mobile = mobileNumber();
        expectProblem(registerKey(api, wallet, "mobile", mobile), 503, "rail-unavailable");
        UUID refused =
                UUID.fromString(keyWithValue(api, wallet, mobile).get("id").asString());
        Api.Reply refusedCode = expectProblem(api.get(qrOf(wallet, refused) + "?amount=10000"), 409, "key-not-active");
        assertThat(refusedCode.string("/keyStatus")).isEqualTo("refused");
        Api.Reply refusedCancel =
                expectProblem(api.post(keysOf(wallet) + "/" + refused + "/cancel", null), 409, "key-not-active");
        assertThat(refusedCancel.string("/keyStatus")).isEqualTo("refused");
    }

    @Test
    void aPaymentWhoseMoneyNeverReachedTheWalletIsNotReturned() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String key = Scenario.mobileKey(api, organization.wallet("customer"));
        TestRailDesk.Transfer failing = TestRailDesk.order(KeyType.MOBILE, key, 36_000);
        TestRailDesk.deliver(failing).expect(200);
        TestRailDesk.reject(failing, StatusReason.MS03).expect(204);
        TestRailDesk.Transfer tooLarge = TestRailDesk.order(KeyType.MOBILE, key, LARGEST_PAYMENT + 1);
        assertThat(decide(tooLarge)).isEqualTo("RJCT AM02");
        Map<UUID, String> payments =
                Map.of(Scenario.paymentOf(api, failing), "failed", Scenario.paymentOf(api, tooLarge), "rejected");
        Footprint before = Footprint.of(organization.id);
        payments.forEach((payment, status) -> {
            Api.Reply refused = expectProblem(
                    api.post(
                            "/api/v1/payments/" + payment + "/return",
                            Map.of("reason", "requested_by_holder"),
                            Keys.fresh()),
                    409,
                    "payment-not-returnable");
            assertThat(refused.string("/paymentStatus")).isEqualTo(status);
            assertThat(refused.string("/paymentId")).isEqualTo(payment.toString());
        });
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
    }

    /**
     * What reaches the rail's endpoints with a valid signature but is not the message expected there: no
     * ISO 20022 message at all, a settlement notice where a transfer goes, a transfer for another
     * participant, a transfer where a notice goes, and a notice that says neither settled nor rejected.
     * None of them is taken as a payment.
     */
    @Test
    void aSignedMessageThatIsNotTheOneTheRailsEndpointExpectsIsInvalid() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String key = Scenario.mobileKey(api, organization.wallet("customer"));
        String participant = participantOf(organization);
        TestRailDesk.Transfer delivered = TestRailDesk.order(KeyType.MOBILE, key, 21_000);
        TestRailDesk.deliver(delivered).expect(200);
        TestRailDesk.Transfer elsewhere = TestRailDesk.order(KeyType.MOBILE, key, 22_000);
        Instant now = TestApplication.CLOCK.instant();
        byte[] toAnother = Messages.transfer(
                new Messages.Delivery(
                        elsewhere.messageId(),
                        elsewhere.transactionId(),
                        elsewhere.endToEndId(),
                        elsewhere.amount(),
                        "COP",
                        elsewhere.acceptedAt(),
                        "Synthetic payer",
                        "0000000000000000000001",
                        TestRailDesk.PAYER_PARTICIPANT,
                        TestRailDesk.PAYER_PARTICIPANT,
                        elsewhere.creditorName(),
                        elsewhere.creditorAccount(),
                        "mobile",
                        key,
                        elsewhere.reference()),
                now);
        String noticeId = "STS" + UUID.randomUUID().toString().replace("-", "").substring(0, 29);
        byte[] notice = Messages.status(
                noticeId,
                now,
                elsewhere.messageId(),
                Messages.PACS_008,
                elsewhere.endToEndId(),
                elsewhere.transactionId(),
                "ACSC",
                null,
                now);
        byte[] noMessage = "A synthetic body that is no ISO 20022 message".getBytes(StandardCharsets.UTF_8);
        Footprint before = Footprint.of(organization.id);
        List<Api.Reply> answers = List.of(
                TestRailDesk.post(participant, "/rail/v1/transfers", noMessage),
                TestRailDesk.post(participant, "/rail/v1/transfers", notice),
                TestRailDesk.post(participant, "/rail/v1/transfers", toAnother),
                TestRailDesk.post(participant, "/rail/v1/status-reports", noMessage),
                TestRailDesk.post(participant, "/rail/v1/status-reports", toAnother),
                TestRailDesk.notice(delivered, "PDNG", null));
        answers.forEach(answer -> expectProblem(answer, 400, "rail-message-invalid"));
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        assertThat(paymentsOf(organization.id, elsewhere))
                .as("nothing was taken as a payment")
                .isZero();
        UUID payment = Scenario.paymentOf(api, delivered);
        assertThat(paymentStatus(api, payment)).isEqualTo("accepted");
        TestRailDesk.settle(delivered).expect(204);
        assertThat(paymentStatus(api, payment)).isEqualTo("completed");
        Invariants.hold(organization.id);
    }

    @Test
    void aSettlementNoticeTheLedgerCannotApplyIsRejectedWithItsReasonAndChangesNothing() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String key = Scenario.mobileKey(api, organization.wallet("customer"));
        TestRailDesk.Transfer neverDelivered = TestRailDesk.order(KeyType.MOBILE, key, 24_000);
        TestRailDesk.Transfer refusedByTheLedger = TestRailDesk.order(KeyType.MOBILE, key, LARGEST_PAYMENT + 1);
        assertThat(decide(refusedByTheLedger)).isEqualTo("RJCT AM02");
        TestRailDesk.Transfer settled = TestRailDesk.order(KeyType.MOBILE, key, 26_000);
        assertThat(decide(settled)).isEqualTo("ACCP");
        TestRailDesk.settle(settled).expect(204);
        Footprint before = Footprint.of(organization.id);
        Map<String, Api.Reply> answers = new LinkedHashMap<>();
        answers.put("unknown_payment", TestRailDesk.notice(neverDelivered, "ACSC", null));
        answers.put("not_accepted", TestRailDesk.notice(refusedByTheLedger, "ACSC", null));
        answers.put("contradicts_outcome", TestRailDesk.notice(settled, "RJCT", StatusReason.MS03.code()));
        answers.forEach((reason, answer) -> {
            expectProblem(answer, 409, "rail-message-rejected");
            assertThat(answer.string("/reason")).as(answer.text()).isEqualTo(reason);
        });
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        assertThat(paymentStatus(api, Scenario.paymentOf(api, settled))).isEqualTo("completed");
        assertThat(paymentStatus(api, Scenario.paymentOf(api, refusedByTheLedger)))
                .isEqualTo("rejected");
        Invariants.hold(organization.id);
    }

    /** The rail's transaction again with other content is a duplicate (AM05); the payment keeps its own. */
    @Test
    void theSameTransactionWithOtherContentIsADuplicateAndChangesNothing() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String key = Scenario.mobileKey(api, organization.wallet("customer"));
        TestRailDesk.Transfer transfer = TestRailDesk.order(KeyType.MOBILE, key, 57_000);
        assertThat(decide(transfer)).isEqualTo("ACCP");
        UUID payment = Scenario.paymentOf(api, transfer);
        Footprint before = Footprint.of(organization.id);
        assertThat(decide(transfer.withAmount(57_001))).isEqualTo("RJCT AM05");
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        Api.Reply kept = api.get("/api/v1/payments/" + payment).expect(200);
        assertThat(kept.string("/status")).isEqualTo("accepted");
        assertThat(kept.number("/amount")).isEqualTo(57_000);
        TestRailDesk.settle(transfer).expect(204);
        assertThat(decide(transfer.withAmount(1))).as("once it settled too").isEqualTo("RJCT AM05");
        Api.Reply completed = api.get("/api/v1/payments/" + payment).expect(200);
        assertThat(completed.string("/status")).isEqualTo("completed");
        assertThat(completed.number("/amount")).isEqualTo(57_000);
        assertThat(paymentsOf(organization.id, transfer)).as("one payment").isEqualTo(1);
        Invariants.hold(organization.id);
    }

    @Test
    void aHoldersDocumentIsGivenOnceAndNoOtherReplacesIt() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        Map<String, String> given = Map.of("type", "cc", "number", "1000000123");
        assertThat(api.put(documentOf(wallet), given).expect(200).string("/holder/document/number"))
                .isEqualTo("1000000123");
        assertThat(api.put(documentOf(wallet), given).expect(200).string("/holder/document/number"))
                .as("the same document again is answered as it is")
                .isEqualTo("1000000123");
        for (Map<String, String> other : List.of(
                Map.of("type", "cc", "number", "1000000124"),
                Map.of("type", "pp", "number", "SYNTH00042"),
                Map.of("type", "nit", "number", "999000222-3"))) {
            Api.Reply refused = expectProblem(api.put(documentOf(wallet), other), 409, "holder-document-already-set");
            assertThat(refused.string("/documentType")).isEqualTo("cc");
        }
        Api.Reply kept = api.get("/api/v1/wallets/" + wallet.id()).expect(200);
        assertThat(kept.string("/holder/document/type")).isEqualTo("cc");
        assertThat(kept.string("/holder/document/number")).isEqualTo("1000000123");
    }

    @Test
    void thePaymentListFiltersByStatusWalletAndPeriodAndPagesByItsCursor() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet first = organization.wallet("customer");
        TestOrg.Wallet second = organization.wallet("customer");
        String firstKey = Scenario.mobileKey(api, first);
        String secondKey = Scenario.mobileKey(api, second);
        UUID completed = Scenario.pay(api, firstKey, 41_000);
        nextMillisecond();
        TestRailDesk.Transfer failing = TestRailDesk.order(KeyType.MOBILE, firstKey, 42_000);
        TestRailDesk.deliver(failing).expect(200);
        TestRailDesk.reject(failing, StatusReason.MS03).expect(204);
        UUID failed = Scenario.paymentOf(api, failing);
        TestApplication.CLOCK.advance(Duration.ofSeconds(1));
        Instant boundary = TestApplication.CLOCK.instant();
        UUID other = Scenario.pay(api, secondKey, 43_000);
        nextMillisecond();
        TestRailDesk.Transfer waiting = TestRailDesk.order(KeyType.MOBILE, firstKey, 44_000);
        TestRailDesk.deliver(waiting).expect(200);
        UUID accepted = Scenario.paymentOf(api, waiting);
        String list = "/api/v1/payments";
        assertThat(listed(api, list + "?walletId=" + first.id())).containsExactly(accepted, failed, completed);
        assertThat(listed(api, list + "?walletId=" + first.id() + "&status=completed"))
                .containsExactly(completed);
        assertThat(listed(api, list + "?status=completed")).containsExactly(other, completed);
        assertThat(listed(api, list + "?status=failed")).containsExactly(failed);
        assertThat(listed(api, list + "?from=" + boundary)).containsExactly(accepted, other);
        assertThat(listed(api, list + "?to=" + boundary)).containsExactly(failed, completed);
        assertThat(listed(api, list + "?from=" + boundary + "&walletId=" + first.id()))
                .containsExactly(accepted);
        assertThat(everyPage(api, list)).containsExactly(accepted, other, failed, completed);
        refusesWrongParameters(api, list);
        TestRailDesk.settle(waiting).expect(204);
        Invariants.hold(organization.id);
    }

    /** The worker asks about a payment whose confirmation is late; the rail answers pending (PDNG). */
    @Test
    void aStatusQueryTheRailAnswersPendingLeavesThePaymentAcceptedUntilTheRailSettlesIt() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String key = Scenario.mobileKey(api, organization.wallet("customer"));
        TestRailDesk.Transfer transfer = TestRailDesk.order(KeyType.MOBILE, key, 52_000);
        assertThat(decide(transfer)).isEqualTo("ACCP");
        UUID payment = Scenario.paymentOf(api, transfer);
        String query = "transfer-status " + participantOf(organization) + " " + transfer.transactionId();
        Footprint accepted = Footprint.of(organization.id);
        TestApplication.CLOCK.advance(Duration.ofMinutes(1));
        Jobs.resolveAwaitingPayments();
        assertThat(railCalls(query)).as("the worker asked the rail").isEqualTo(1);
        assertThat(paymentStatus(api, payment))
                .as("the rail has not settled it")
                .isEqualTo("accepted");
        assertThat(Footprint.of(organization.id)).isEqualTo(accepted);
        TestRailDesk.settleSilently(transfer);
        Jobs.resolveAwaitingPayments();
        assertThat(railCalls(query)).isEqualTo(2);
        assertThat(paymentStatus(api, payment)).isEqualTo("completed");
        assertThat(Footprint.of(organization.id).entries() - accepted.entries())
                .as("one entry")
                .isEqualTo(1);
        Invariants.hold(organization.id);
    }

    /** The rail never got a return: the worker asks, learns it is unknown there, and sends it again. */
    @Test
    void aReturnTheRailNeverReceivedIsSentAgainByTheWorkerAsTheSameMessage() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID payment = Scenario.pay(api, Scenario.mobileKey(api, organization.wallet("customer")), 64_000);
        TestRail rail = TestApplication.bean(TestRail.class);
        String participant = participantOf(organization);
        rail.nextReturns(participant, TestRail.Script.NO_ANSWER);
        Api.Reply asked = api.post(
                        "/api/v1/payments/" + payment + "/return",
                        Map.of("reason", "requested_by_holder"),
                        Keys.fresh())
                .expect(200);
        assertThat(asked.string("/latestReturn/status")).isEqualTo("pending");
        List<String> sent = sentReturns(participant);
        assertThat(sent).hasSize(1);
        assertThat(rail.returnsOf(participant)).as("the rail never got it").isEmpty();
        Footprint pending = Footprint.of(organization.id);
        TestApplication.CLOCK.advance(Duration.ofMinutes(1));
        Jobs.resolvePendingReturns();
        String message = sent.getFirst().substring(("return " + participant + " ").length());
        assertThat(railCalls("return-status " + participant + " " + message))
                .as("the worker asked first")
                .isEqualTo(1);
        assertThat(sentReturns(participant))
                .as("then sent the same message again")
                .containsExactly(sent.getFirst(), sent.getFirst());
        assertThat(rail.returnsOf(participant)).hasSize(1);
        Api.Reply returned = api.get("/api/v1/payments/" + payment).expect(200);
        assertThat(returned.string("/status")).isEqualTo("returned");
        assertThat(returned.string("/latestReturn/status")).isEqualTo("completed");
        assertThat(Footprint.of(organization.id).entries() - pending.entries())
                .as("the return's one entry")
                .isEqualTo(1);
        Invariants.hold(organization.id);
    }

    /**
     * A registration and a cancellation the rail left unanswered stay half-done, pending and cancelling.
     * Once they have waited longer than either takes, the worker takes each key out of the rail's
     * directory and ends it as its owner last asked: refused and cancelled.
     */
    @Test
    void theWorkerSettlesAKeyLeftPendingAndAKeyLeftCancelling() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        Api.Reply cancelling = activeKey(api, wallet);
        String cancellingValue = cancelling.string("/value");
        String pendingValue = mobileNumber();
        TestRail rail = TestApplication.bean(TestRail.class);
        String participant = participantOf(organization);
        rail.nextKeys(participant, TestRail.Script.NO_ANSWER, TestRail.Script.NO_ANSWER);
        expectProblem(registerKey(api, wallet, "mobile", pendingValue), 503, "rail-unavailable");
        rail.nextKeys(participant, TestRail.Script.NO_ANSWER);
        expectProblem(api.post(keysOf(wallet) + "/" + cancelling.id() + "/cancel", null), 503, "rail-unavailable");
        assertThat(keyStatus(api, wallet, pendingValue)).isEqualTo("pending");
        assertThat(keyStatus(api, wallet, cancellingValue)).isEqualTo("cancelling");
        // From the moment it is cancelling, no payment reaches the key, though the rail still lists it.
        assertThat(decide(TestRailDesk.order(KeyType.MOBILE, cancellingValue, 18_000)))
                .isEqualTo("RJCT AC03");
        TestApplication.CLOCK.advance(Duration.ofMinutes(3));
        Jobs.settleUnfinishedKeys();
        JsonNode refused = keyWithValue(api, wallet, pendingValue);
        assertThat(refused.get("status").asString()).isEqualTo("refused");
        assertThat(refused.get("refusal").asString()).isEqualTo("no_answer");
        assertThat(keyStatus(api, wallet, cancellingValue)).isEqualTo("cancelled");
        assertThat(rail.resolve(KeyType.MOBILE, pendingValue)).isEmpty();
        assertThat(rail.resolve(KeyType.MOBILE, cancellingValue))
                .as("the rail forgot it")
                .isEmpty();
    }

    // Payouts and refunds

    @Test
    void aPayoutThatIsNotTheOrganizationsIsNotFound() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID unknown = UUID.randomUUID();
        Footprint before = Footprint.of(organization.id);
        expectProblem(api.get("/api/v1/payouts/" + unknown), 404, "payout-not-found");
        expectProblem(api.post("/api/v1/payouts/" + unknown + "/cancel", null), 404, "payout-not-found");
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
    }

    @Test
    void aDestinationThatIsNotTheWalletsIsNotFound() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = payee(organization, "merchant", 2_000_000);
        TestOrg.Wallet other = payee(organization, "customer", 0);
        UUID othersDestination = destination(api, other, "9001", "1234567890");
        Footprint before = Footprint.of(organization.id);
        for (UUID destination : List.of(othersDestination, UUID.randomUUID())) {
            expectProblem(requestPayout(api, wallet.id(), destination, 150_000), 404, "payout-destination-not-found");
            expectProblem(
                    api.post(destinationsOf(wallet) + "/" + destination + "/deactivate", null),
                    404,
                    "payout-destination-not-found");
        }
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        assertThat(destinationStatuses(api, other)).isEqualTo(Map.of(othersDestination, "active"));
    }

    @Test
    void aBatchThatIsNotTheOrganizationsIsNotFound() {
        Api api = TestOrg.create().api();
        UUID unknown = UUID.randomUUID();
        expectProblem(api.get("/api/v1/payouts/batches/" + unknown), 404, "payout-batch-not-found");
        expectProblem(api.get("/api/v1/payouts/batches/" + unknown + "/file"), 404, "payout-batch-not-found");
    }

    @Test
    void aRefundThatIsNotThePaymentsIsNotFound() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String key = Scenario.mobileKey(api, organization.wallet("customer"));
        UUID refunded = Scenario.pay(api, key, 120_000);
        UUID other = Scenario.pay(api, key, 130_000);
        UUID refund = refund(api, refunded, 20_000, "goods_returned").id();
        assertThat(api.get(refundOf(refunded, refund)).expect(200).string("/status"))
                .isEqualTo("completed");
        expectProblem(api.get(refundOf(other, refund)), 404, "refund-not-found");
        expectProblem(api.get(refundOf(refunded, UUID.randomUUID())), 404, "refund-not-found");
        expectProblem(api.get(refundOf(UUID.randomUUID(), refund)), 404, "payment-not-found");
        Invariants.hold(organization.id);
    }

    @Test
    void aClosedWalletOrAWalletInDollarsTakesNoDestinationAndNoPayout() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet closed = payee(organization, "merchant", 0);
        UUID destination = destination(api, closed, "9001", "1234567890");
        api.post("/api/v1/wallets/" + closed.id() + "/close", null).expect(200);
        Map<String, UUID> wallets = Map.of("closed", closed.id(), "currency", dollarWallet(api));
        Footprint before = Footprint.of(organization.id);
        wallets.forEach((reason, walletId) -> {
            Api.Reply added = expectProblem(
                    api.post(
                            "/api/v1/wallets/" + walletId + "/payout-destinations",
                            Map.of("bankCode", "9002", "accountType", "checking", "accountNumber", "2234567890"),
                            Keys.fresh()),
                    422,
                    "wallet-takes-no-payouts");
            assertThat(added.string("/reason")).isEqualTo(reason);
            assertThat(added.string("/walletId")).isEqualTo(walletId.toString());
            Api.Reply requested =
                    expectProblem(requestPayout(api, walletId, destination, 150_000), 422, "wallet-takes-no-payouts");
            assertThat(requested.string("/reason")).isEqualTo(reason);
        });
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
    }

    @Test
    void aDeactivatedDestinationTakesNoPayoutAndItsBankAccountMayBeAddedAgain() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = payee(organization, "merchant", 2_000_000);
        UUID destination = destination(api, wallet, "9001", "1234567890");
        String deactivate = destinationsOf(wallet) + "/" + destination + "/deactivate";
        Api.Reply deactivated = api.post(deactivate, null).expect(200);
        assertThat(deactivated.string("/status")).isEqualTo("inactive");
        assertThat(deactivated.string("/deactivatedAt")).isNotNull();
        assertThat(api.post(deactivate, null).expect(200).string("/deactivatedAt"))
                .as("deactivated once")
                .isEqualTo(deactivated.string("/deactivatedAt"));
        Footprint before = Footprint.of(organization.id);
        Api.Reply refused = expectProblem(
                requestPayout(api, wallet.id(), destination, 150_000), 422, "payout-destination-inactive");
        assertThat(refused.string("/destinationId")).isEqualTo(destination.toString());
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        UUID again = destination(api, wallet, "9001", "1234567890");
        assertThat(destinationStatuses(api, wallet)).isEqualTo(Map.of(destination, "inactive", again, "active"));
    }

    @Test
    void theSameBankAccountTwiceOnAWalletIsOneDestination() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = payee(organization, "merchant", 0);
        UUID first = destination(api, wallet, "9001", "1234567890");
        Footprint before = Footprint.of(organization.id);
        // The same bank and number, whatever kind of account the request calls it.
        Api.Reply twice = expectProblem(
                api.post(
                        destinationsOf(wallet),
                        Map.of("bankCode", "9001", "accountType", "checking", "accountNumber", "1234567890"),
                        Keys.fresh()),
                409,
                "payout-destination-already-exists");
        assertThat(twice.string("/destinationId")).isEqualTo(first.toString());
        assertThat(Footprint.of(organization.id))
                .as("nothing kept under its key")
                .isEqualTo(before);
        UUID otherBank = destination(api, wallet, "9002", "1234567890");
        assertThat(destinationStatuses(api, wallet)).isEqualTo(Map.of(first, "active", otherBank, "active"));
    }

    @Test
    void aPayoutBelowTheSmallestOrAboveTheLargestIsRefused() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = payee(organization, "merchant", LARGEST_PAYOUT + 200_000);
        UUID destination = destination(api, wallet, "9001", "1234567890");
        Footprint before = Footprint.of(organization.id);
        for (long amount : new long[] {0, SMALLEST_PAYOUT - 1, LARGEST_PAYOUT + 1}) {
            Api.Reply refused = expectProblem(
                    requestPayout(api, wallet.id(), destination, amount), 422, "payout-amount-out-of-range");
            assertThat(refused.number("/minimum")).isEqualTo(SMALLEST_PAYOUT);
            assertThat(refused.number("/maximum")).isEqualTo(LARGEST_PAYOUT);
            assertThat(refused.string("/pointer")).isEqualTo("#/amount");
        }
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        // Both ends are payouts; cancelled, their money goes back to the wallet.
        for (long amount : new long[] {SMALLEST_PAYOUT, LARGEST_PAYOUT}) {
            UUID payout = payout(api, wallet, destination, amount);
            assertThat(api.post("/api/v1/payouts/" + payout + "/cancel", null)
                            .expect(200)
                            .string("/status"))
                    .isEqualTo("cancelled");
        }
        Invariants.hold(organization.id);
    }

    /** The bank refuses a batch's file, then does not answer: each time, the worker sends the same file again. */
    @Test
    void aBatchTheBankRefusedOrLeftUnansweredIsSentAgainWithTheSameFile() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = payee(organization, "merchant", 2_000_000);
        UUID payout = payout(api, wallet, destination(api, wallet, "9001", "1234567890"), 250_000);
        String participant = participantOf(organization);
        TestBank bank = TestApplication.bean(TestBank.class);
        bank.nextUploads(participant, TestBank.Script.REFUSE, TestBank.Script.NO_ANSWER);
        UUID batch = closeBatch(api);
        Jobs.exchangeWithTheBank();
        JsonNode refused = batchOf(api, batch);
        assertThat(refused.get("status").asString()).isEqualTo("closed");
        assertThat(refused.get("sendAttempts").asInt()).isEqualTo(1);
        assertThat(refused.get("lastError").asString()).startsWith("refused");
        Jobs.exchangeWithTheBank();
        JsonNode unanswered = batchOf(api, batch);
        assertThat(unanswered.get("status").asString()).isEqualTo("closed");
        assertThat(unanswered.get("sendAttempts").asInt()).isEqualTo(2);
        assertThat(unanswered.get("lastError").asString()).startsWith("no_answer");
        assertThat(payoutStatus(api, payout)).isEqualTo("batched");
        Jobs.exchangeWithTheBank();
        JsonNode sent = batchOf(api, batch);
        assertThat(sent.get("status").asString()).isEqualTo("sent");
        assertThat(sent.get("sendAttempts").asInt()).isEqualTo(3);
        assertThat(bank.uploadsOf(participant)).as("the bank has the file once").hasSize(1);
        assertThat(bank.uploadsOf(participant).getFirst().file().content())
                .as("the batch's own bytes")
                .isEqualTo(api.get("/api/v1/payouts/batches/" + batch + "/file")
                        .expect(200)
                        .bytes());
        bank.close(participant, Map.of());
        Jobs.exchangeWithTheBank();
        assertThat(payoutStatus(api, payout)).isEqualTo("paid");
        Invariants.hold(organization.id);
    }

    /** The bank does not answer when the worker reads its outbox: its report waits and applies later, once. */
    @Test
    void anOutboxTheBankDidNotAnswerIsReadAgainAndItsReportAppliesOnce() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = payee(organization, "merchant", 2_000_000);
        UUID payout = payout(api, wallet, destination(api, wallet, "9001", "1234567890"), 240_000);
        String participant = participantOf(organization);
        closeBatch(api);
        Jobs.exchangeWithTheBank();
        assertThat(payoutStatus(api, payout)).isEqualTo("sent");
        TestBank bank = TestApplication.bean(TestBank.class);
        bank.close(participant, Map.of());
        bank.nextReads(participant, TestBank.Script.NO_ANSWER);
        Footprint sent = Footprint.of(organization.id);
        Jobs.exchangeWithTheBank();
        assertThat(payoutStatus(api, payout)).as("its report waits at the bank").isEqualTo("sent");
        assertThat(Footprint.of(organization.id)).isEqualTo(sent);
        Jobs.exchangeWithTheBank();
        Jobs.exchangeWithTheBank();
        assertThat(payoutStatus(api, payout)).isEqualTo("paid");
        assertThat(settlementsOf(payout)).as("one settlement entry").isEqualTo(1);
        Invariants.hold(organization.id);
    }

    /**
     * A bank's file the ledger cannot read (a notice of a returned payout that names no end-to-end
     * identifier) is kept as unreadable and changes nothing; the bank's next file is still read and applied.
     */
    @Test
    void aBankFileTheLedgerCannotReadIsKeptAsUnreadableAndTheNextOneStillApplies() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = payee(organization, "merchant", 2_000_000);
        UUID payout = payout(api, wallet, destination(api, wallet, "9001", "1234567890"), 260_000);
        String participant = participantOf(organization);
        closeBatch(api);
        Jobs.exchangeWithTheBank();
        TestBank bank = TestApplication.bean(TestBank.class);
        BankMessages.Transaction transaction =
                bank.transactionOf(participant, payout).orElseThrow();
        String unreadable = bank.returnPaid(
                participant,
                List.of(new BankMessages.Returned(transaction.instructionId(), null, transaction.amount(), "AC04")));
        Footprint before = Footprint.of(organization.id);
        Jobs.exchangeWithTheBank();
        assertThat(bankFileStatus(organization.id, unreadable)).contains("unreadable");
        assertThat(payoutStatus(api, payout)).isEqualTo("sent");
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        bank.close(participant, Map.of());
        Jobs.exchangeWithTheBank();
        assertThat(payoutStatus(api, payout)).isEqualTo("paid");
        Invariants.hold(organization.id);
    }

    /**
     * The bank says it returned a payout it had rejected, and returned a payout that is none of the
     * organization's: the first answer is recorded as contradictory and the second as unknown, and neither
     * moves money.
     */
    @Test
    void anAnswerThatContradictsHowAPayoutEndedIsContradictoryAndOneAboutNoPayoutIsUnknown() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = payee(organization, "merchant", 2_000_000);
        UUID payout = payout(api, wallet, destination(api, wallet, "9001", "1234567890"), 270_000);
        String participant = participantOf(organization);
        closeBatch(api);
        Jobs.exchangeWithTheBank();
        TestBank bank = TestApplication.bean(TestBank.class);
        bank.close(participant, Map.of(payout, "AC01"));
        Jobs.exchangeWithTheBank();
        assertThat(payoutStatus(api, payout)).isEqualTo("rejected");
        BankMessages.Transaction rejected =
                bank.transactionOf(participant, payout).orElseThrow();
        String nobody = UUID.randomUUID().toString().replace("-", "");
        Footprint before = Footprint.of(organization.id);
        String notice = bank.returnPaid(
                participant,
                List.of(
                        new BankMessages.Returned(
                                rejected.instructionId(), rejected.endToEndId(), rejected.amount(), "AC04"),
                        new BankMessages.Returned("9-9", nobody, 123_400, "AC04")));
        Jobs.exchangeWithTheBank();
        assertThat(Footprint.of(organization.id)).as("neither moved money").isEqualTo(before);
        Api.Reply detail = api.get("/api/v1/payouts/" + payout).expect(200);
        assertThat(detail.string("/status")).isEqualTo("rejected");
        List<String> answers = new ArrayList<>();
        for (JsonNode answer : detail.at("/bankAnswers")) {
            answers.add(answer.get("answer").asString() + " "
                    + answer.get("outcome").asString());
        }
        assertThat(answers).containsExactly("rejected applied", "returned contradictory");
        assertThat(unknownAnswer(organization.id, notice, nobody)).contains("unknown");
        assertThat(bankFileStatus(organization.id, notice)).contains("applied");
        Invariants.hold(organization.id);
    }

    /**
     * The worker asks the bank about a batch it sent a while ago and has no answer for; the bank has not
     * processed it yet, so nothing changes until its report arrives.
     */
    @Test
    void aBatchTheBankHasNotProcessedYetIsAskedAboutAndWaitsForItsReport() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = payee(organization, "merchant", 2_000_000);
        UUID payout = payout(api, wallet, destination(api, wallet, "9001", "1234567890"), 280_000);
        String participant = participantOf(organization);
        UUID batch = closeBatch(api);
        Jobs.exchangeWithTheBank();
        assertThat(batchOf(api, batch).get("statusQueries").asInt())
                .as("not asked so soon")
                .isZero();
        Footprint sent = Footprint.of(organization.id);
        TestApplication.CLOCK.advance(Duration.ofMinutes(2));
        Jobs.exchangeWithTheBank();
        JsonNode asked = batchOf(api, batch);
        assertThat(asked.get("statusQueries").asInt())
                .as("the worker asked the bank once")
                .isEqualTo(1);
        assertThat(asked.get("status").asString()).isEqualTo("sent");
        assertThat(payoutStatus(api, payout)).isEqualTo("sent");
        assertThat(Footprint.of(organization.id)).isEqualTo(sent);
        TestApplication.bean(TestBank.class).close(participant, Map.of());
        Jobs.exchangeWithTheBank();
        assertThat(payoutStatus(api, payout)).isEqualTo("paid");
        assertThat(batchOf(api, batch).get("status").asString()).isEqualTo("answered");
        Invariants.hold(organization.id);
    }

    @Test
    void thePayoutListFiltersByStatusWalletBatchAndPeriodAndPagesByItsCursor() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet first = payee(organization, "merchant", 3_000_000);
        TestOrg.Wallet second = payee(organization, "customer", 3_000_000);
        UUID firstDestination = destination(api, first, "9001", "1234567890");
        UUID secondDestination = destination(api, second, "9003", "3234567890");
        UUID oldest = payout(api, first, firstDestination, 150_000);
        nextMillisecond();
        UUID older = payout(api, first, firstDestination, 160_000);
        UUID batch = closeBatch(api);
        TestApplication.CLOCK.advance(Duration.ofSeconds(1));
        Instant boundary = TestApplication.CLOCK.instant();
        UUID cancelled = payout(api, first, firstDestination, 170_000);
        api.post("/api/v1/payouts/" + cancelled + "/cancel", null).expect(200);
        nextMillisecond();
        UUID newest = payout(api, second, secondDestination, 180_000);
        String list = "/api/v1/payouts";
        assertThat(listed(api, list + "?walletId=" + first.id())).containsExactly(cancelled, older, oldest);
        assertThat(listed(api, list + "?walletId=" + first.id() + "&status=batched"))
                .containsExactly(older, oldest);
        assertThat(listed(api, list + "?status=cancelled")).containsExactly(cancelled);
        assertThat(listed(api, list + "?status=requested")).containsExactly(newest);
        assertThat(listed(api, list + "?batchId=" + batch)).containsExactly(older, oldest);
        assertThat(listed(api, list + "?from=" + boundary)).containsExactly(newest, cancelled);
        assertThat(listed(api, list + "?to=" + boundary)).containsExactly(older, oldest);
        assertThat(listed(api, list + "?from=" + boundary + "&walletId=" + second.id()))
                .containsExactly(newest);
        assertThat(everyPage(api, list)).containsExactly(newest, cancelled, older, oldest);
        refusesWrongParameters(api, list);
        // Nothing of the organization is left in transit: what waits is cancelled, what was batched is paid.
        api.post("/api/v1/payouts/" + newest + "/cancel", null).expect(200);
        Jobs.exchangeWithTheBank();
        TestApplication.bean(TestBank.class).close(participantOf(organization), Map.of());
        Jobs.exchangeWithTheBank();
        assertThat(listed(api, list + "?status=paid")).containsExactly(older, oldest);
        Invariants.hold(organization.id);
    }

    /**
     * Two refunds the rail left without an answer: the first never reached it, and the worker sends the
     * same message again; the second it settled with its answer lost, and the worker asks about it. Each
     * ends once.
     */
    @Test
    void aRefundTheRailNeverAnsweredIsSettledByTheWorkerOnce() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID payment = Scenario.pay(api, Scenario.mobileKey(api, organization.wallet("customer")), 300_000);
        TestRail rail = TestApplication.bean(TestRail.class);
        String participant = participantOf(organization);
        rail.nextReturns(participant, TestRail.Script.NO_ANSWER, TestRail.Script.LOST_ANSWER);
        Api.Reply neverReceived = refund(api, payment, 50_000, "goods_returned");
        Api.Reply answerLost = refund(api, payment, 70_000, "order_cancelled");
        assertThat(neverReceived.string("/status")).isEqualTo("pending");
        assertThat(answerLost.string("/status")).isEqualTo("pending");
        assertThat(api.get("/api/v1/payments/" + payment).expect(200).number("/refundPendingAmount"))
                .isEqualTo(120_000);
        assertThat(rail.returnsOf(participant))
                .as("only the second reached the rail")
                .hasSize(1);
        TestApplication.CLOCK.advance(Duration.ofMinutes(1));
        Jobs.resolvePendingRefunds();
        for (Api.Reply refund : List.of(neverReceived, answerLost)) {
            Api.Reply resolved = api.get(refundOf(payment, refund.id())).expect(200);
            assertThat(resolved.string("/status")).isEqualTo("completed");
            assertThat(resolved.string("/entryId")).isNotNull();
        }
        assertThat(sentReturns(participant)).as("the first one sent twice").hasSize(3);
        assertThat(new HashSet<>(sentReturns(participant)))
                .as("as the same message")
                .hasSize(2);
        assertThat(rail.returnsOf(participant)).as("each reached the rail once").hasSize(2);
        Api.Reply refunded = api.get("/api/v1/payments/" + payment).expect(200);
        assertThat(refunded.string("/status")).isEqualTo("completed");
        assertThat(refunded.number("/refundedAmount")).isEqualTo(120_000);
        assertThat(refunded.number("/refundPendingAmount")).isZero();
        Invariants.hold(organization.id);
    }

    // Helpers

    /** The answer, after checking that it is the problem expected; the message carries the body when it is not. */
    private static Api.Reply expectProblem(Api.Reply reply, int status, String problem) {
        assertThat(reply.status()).as(reply.text()).isEqualTo(status);
        assertThat(reply.problem()).as(reply.text()).isEqualTo(problem);
        return reply;
    }

    /** The organization's participant of the rail, once it is enrolled. */
    private static String participantOf(TestOrg organization) {
        String participant = TestApplication.bean(TestRail.class).participantOf(organization.id);
        assertThat(participant)
                .as("the organization is a participant of the rail")
                .isNotNull();
        return participant;
    }

    /** A Colombian mobile number no other test has: the rail's directory is shared by the whole run. */
    private static String mobileNumber() {
        return "3"
                + String.format(
                        Locale.ROOT,
                        "%09d",
                        Math.floorMod(UUID.randomUUID().getLeastSignificantBits(), 1_000_000_000L));
    }

    /** A CC number of ten digits, different for each holder: documents are unique within an organization. */
    private static String documentNumber() {
        return "1"
                + String.format(
                        Locale.ROOT,
                        "%09d",
                        Math.floorMod(UUID.randomUUID().getLeastSignificantBits(), 1_000_000_000L));
    }

    /** Moves the clock past this millisecond: the next time-ordered identifier sorts after the last one. */
    private static void nextMillisecond() {
        TestApplication.CLOCK.advance(Duration.ofMillis(2));
    }

    private static String keysOf(TestOrg.Wallet wallet) {
        return "/api/v1/wallets/" + wallet.id() + "/payment-keys";
    }

    private static String qrOf(TestOrg.Wallet wallet, UUID keyId) {
        return keysOf(wallet) + "/" + keyId + "/qr-code";
    }

    private static String documentOf(TestOrg.Wallet wallet) {
        return "/api/v1/wallets/" + wallet.id() + "/holder/document";
    }

    private static Api.Reply registerKey(Api api, TestOrg.Wallet wallet, String type, String value) {
        return registerKey(api, wallet, type, value, Keys.fresh());
    }

    /** Registers a key of that type; the value goes only when there is one, as the ledger writes the others. */
    private static Api.Reply registerKey(Api api, TestOrg.Wallet wallet, String type, String value, String key) {
        Map<String, Object> body = new HashMap<>();
        body.put("type", type);
        if (value != null) {
            body.put("value", value);
        }
        return api.post(keysOf(wallet), body, key);
    }

    /** A new mobile key of the wallet, active at the rail; its answer carries its identifier and its value. */
    private static Api.Reply activeKey(Api api, TestOrg.Wallet wallet) {
        Api.Reply key = registerKey(api, wallet, "mobile", mobileNumber()).expect(201);
        assertThat(key.string("/status")).isEqualTo("active");
        return key;
    }

    /** The wallet's key with that value, as the API lists it. */
    private static JsonNode keyWithValue(Api api, TestOrg.Wallet wallet, String value) {
        for (JsonNode key : api.get(keysOf(wallet)).expect(200).at("/items")) {
            if (value.equals(key.path("value").asString(null))) {
                return key;
            }
        }
        throw new AssertionError("The wallet has no key " + value);
    }

    private static String keyStatus(Api api, TestOrg.Wallet wallet, String value) {
        return keyWithValue(api, wallet, value).get("status").asString();
    }

    /** A new wallet in US dollars, a currency the ledger supports and the rail and the bank do not. */
    private static UUID dollarWallet(Api api) {
        String reference = "CUS-" + UUID.randomUUID().toString().substring(0, 12);
        Map<String, Object> holder =
                Map.of("kind", "customer", "externalReference", reference, "name", "Synthetic holder " + reference);
        return api.post("/api/v1/wallets", Map.of("holder", holder, "currency", "USD"))
                .expect(201)
                .id();
    }

    /** The ledger's answer to the transfer the rail delivers: ACCP, or RJCT with its reason. */
    private static String decide(TestRailDesk.Transfer transfer) {
        return TestRailDesk.decision(TestRailDesk.deliver(transfer).expect(200));
    }

    private static String paymentStatus(Api api, UUID payment) {
        return api.get("/api/v1/payments/" + payment).expect(200).string("/status");
    }

    /** How many payments of the organization carry the rail's transaction. */
    private static long paymentsOf(UUID organizationId, TestRailDesk.Transfer transfer) {
        return TestApplication.jdbc()
                .sql("""
                        SELECT count(*) FROM payments.incoming_payments
                        WHERE organization_id = :org AND rail_transaction_id = :tx""")
                .param("org", organizationId)
                .param("tx", transfer.transactionId())
                .query(Long.class)
                .single();
    }

    /** How many times the ledger made this very call to the rail. */
    private static long railCalls(String call) {
        return TestApplication.bean(TestRail.class).calls().stream()
                .filter(call::equals)
                .count();
    }

    /** Every return and refund the participant sent the rail, in order, each as its call with its message. */
    private static List<String> sentReturns(String participant) {
        String prefix = "return " + participant + " ";
        return TestApplication.bean(TestRail.class).calls().stream()
                .filter(call -> call.startsWith(prefix))
                .toList();
    }

    private static Api.Reply refund(Api api, UUID payment, long amount, String reason) {
        return api.post(
                        "/api/v1/payments/" + payment + "/refunds",
                        Map.of("amount", amount, "reason", reason),
                        Keys.fresh())
                .expect(201);
    }

    private static String refundOf(UUID payment, UUID refund) {
        return "/api/v1/payments/" + payment + "/refunds/" + refund;
    }

    /** A wallet whose holder has an identity document of its own, with that much money in it (none when zero). */
    private static TestOrg.Wallet payee(TestOrg organization, String kind, long funds) {
        TestOrg.Wallet wallet = organization.wallet(kind);
        organization
                .api()
                .put(documentOf(wallet), Map.of("type", "cc", "number", documentNumber()))
                .expect(200);
        if (funds > 0) {
            organization.fund(wallet, funds);
        }
        return wallet;
    }

    private static String destinationsOf(TestOrg.Wallet wallet) {
        return "/api/v1/wallets/" + wallet.id() + "/payout-destinations";
    }

    /** A new savings account of a bank of the bank's directory, as a destination of the wallet. */
    private static UUID destination(Api api, TestOrg.Wallet wallet, String bankCode, String accountNumber) {
        return api.post(
                        destinationsOf(wallet),
                        Map.of("bankCode", bankCode, "accountType", "savings", "accountNumber", accountNumber),
                        Keys.fresh())
                .expect(201)
                .id();
    }

    /** The wallet's destinations, each with its status. */
    private static Map<UUID, String> destinationStatuses(Api api, TestOrg.Wallet wallet) {
        Map<UUID, String> statuses = new HashMap<>();
        for (JsonNode destination : api.get(destinationsOf(wallet)).expect(200).at("/items")) {
            statuses.put(
                    UUID.fromString(destination.get("id").asString()),
                    destination.get("status").asString());
        }
        return statuses;
    }

    private static Api.Reply requestPayout(Api api, UUID walletId, UUID destinationId, long amount) {
        return api.post(
                "/api/v1/payouts",
                Map.of("walletId", walletId, "destinationId", destinationId, "amount", amount),
                Keys.fresh());
    }

    private static UUID payout(Api api, TestOrg.Wallet wallet, UUID destination, long amount) {
        return requestPayout(api, wallet.id(), destination, amount).expect(201).id();
    }

    private static String payoutStatus(Api api, UUID payout) {
        return api.get("/api/v1/payouts/" + payout).expect(200).string("/status");
    }

    /** Closes a batch now with what the organization requested so far; answers the batch. */
    private static UUID closeBatch(Api api) {
        return UUID.fromString(
                api.post("/api/v1/payouts/batches", null).expect(201).string("/items/0/id"));
    }

    private static JsonNode batchOf(Api api, UUID batch) {
        return api.get("/api/v1/payouts/batches/" + batch).expect(200).at("/batch");
    }

    private static long settlementsOf(UUID payout) {
        return TestApplication.jdbc()
                .sql("""
                        SELECT count(*) FROM ledger.entries
                        WHERE kind = 'payout_settlement' AND origin_id = :payout""")
                .param("payout", payout)
                .query(Long.class)
                .single();
    }

    /** How the ledger kept a file it took from the bank's outbox: applied, repeated or unreadable. */
    private static Optional<String> bankFileStatus(UUID organizationId, String bankFileId) {
        return TestApplication.jdbc()
                .sql("""
                        SELECT status FROM payouts.bank_files
                        WHERE organization_id = :org AND bank_file_id = :file""")
                .param("org", organizationId)
                .param("file", bankFileId)
                .query(String.class)
                .optional();
    }

    /** What the ledger recorded of a transaction of a bank's file that names no payout of the organization. */
    private static Optional<String> unknownAnswer(UUID organizationId, String bankFileId, String endToEndId) {
        return TestApplication.jdbc()
                .sql("""
                        SELECT a.outcome FROM payouts.bank_answers a JOIN payouts.bank_files f ON f.id = a.file_id
                        WHERE f.organization_id = :org AND f.bank_file_id = :file AND a.end_to_end_id = :endToEnd
                            AND a.payout_id IS NULL""")
                .param("org", organizationId)
                .param("file", bankFileId)
                .param("endToEnd", endToEndId)
                .query(String.class)
                .optional();
    }

    private static List<UUID> ids(Api.Reply page) {
        List<UUID> found = new ArrayList<>();
        for (JsonNode item : page.at("/items")) {
            found.add(UUID.fromString(item.get("id").asString()));
        }
        return found;
    }

    private static List<UUID> listed(Api api, String path) {
        return ids(api.get(path).expect(200));
    }

    /** Every item of a list, read one per page by following each page's cursor; the last page carries none. */
    private static List<UUID> everyPage(Api api, String list) {
        List<UUID> found = new ArrayList<>();
        String cursor = null;
        do {
            Api.Reply page = api.get(list + "?limit=1" + (cursor == null ? "" : "&cursor=" + cursor))
                    .expect(200);
            assertThat(page.at("/items").size()).as("one item a page").isEqualTo(1);
            found.addAll(ids(page));
            cursor = page.string("/nextCursor");
        } while (cursor != null && found.size() < 50);
        return found;
    }

    /** A list refuses a cursor it never gave, an unknown status, a period that is no instant, a limit over 200. */
    private static void refusesWrongParameters(Api api, String list) {
        Map<String, String> wrong = new LinkedHashMap<>();
        wrong.put("cursor", "not-a-cursor");
        wrong.put("status", "settled");
        wrong.put("from", "yesterday");
        wrong.put("to", "tomorrow");
        wrong.put("limit", "201");
        wrong.forEach((parameter, value) -> {
            Api.Reply refused = expectProblem(api.get(list + "?" + parameter + "=" + value), 400, "invalid-parameter");
            assertThat(refused.string("/parameter")).isEqualTo(parameter);
        });
    }
}
