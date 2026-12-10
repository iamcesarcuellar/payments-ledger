package com.iamcesarcuellar.ledger.tests.edgecases;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.simulator.bank.BankMessages;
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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * A merchant's settlement (ADR 105) with every step a payout and a payment can take: what each step did to the wallet,
 * where the money of a payout went back, and that the settlement still closes at the wallet's balance in the ledger.
 */
@Tag("edge-cases")
class MerchantSettlementTest {

    private record Merchant(TestOrg.Wallet wallet, UUID destination) {}

    /** A merchant's wallet, with its holder's document and a destination at the bank. */
    private static Merchant merchant(TestOrg organization) {
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("merchant");
        api.put("/api/v1/wallets/" + wallet.id() + "/holder/document", Map.of("type", "nit", "number", "999000222-3"))
                .expect(200);
        UUID destination = api.post(
                        "/api/v1/wallets/" + wallet.id() + "/payout-destinations",
                        Map.of("bankCode", "9001", "accountType", "savings", "accountNumber", "1234567890"),
                        Keys.fresh())
                .expect(201)
                .id();
        return new Merchant(wallet, destination);
    }

    private static UUID payout(Api api, Merchant merchant, long amount) {
        return api.post(
                        "/api/v1/payouts",
                        Map.of(
                                "walletId",
                                merchant.wallet().id(),
                                "destinationId",
                                merchant.destination(),
                                "amount",
                                amount),
                        Keys.fresh())
                .expect(201)
                .id();
    }

    /** The identifier of the bank's file that carries the payout. */
    private static String fileOf(TestBank bank, String participant, BankMessages.Transaction transaction) {
        return bank.uploadsOf(participant).stream()
                .filter(uploaded -> uploaded.batch().transactions().stream()
                        .anyMatch(each -> each.endToEndId().equals(transaction.endToEndId())))
                .findFirst()
                .orElseThrow()
                .file()
                .messageId();
    }

    /** The settlement from a day before the test until now: the whole life of the test's own organization. */
    private static String query(TestOrg.Wallet wallet) {
        return "?walletId=" + wallet.id() + "&from="
                + TestApplication.CLOCK.instant().minus(Duration.ofDays(1));
    }

    private static JsonNode settlement(Api api, Merchant merchant) {
        JsonNode settlement = api.get("/api/v1/reports/merchant-settlement" + query(merchant.wallet()))
                .expect(200)
                .json();
        assertThat(settlement.get("balanced").asBoolean())
                .as("the settlement's checks " + settlement.get("checks"))
                .isTrue();
        assertThat(settlement.get("computedClosing").asLong())
                .isEqualTo(settlement.get("closingBalance").asLong());
        assertThat(settlement.get("closingBalance").asLong())
                .isEqualTo(settlement.get("ledgerBalance").asLong());
        return settlement;
    }

    /** The operations of the settlement that are of that operation, as type and where the money went back. */
    private static List<String> stepsOf(JsonNode settlement, UUID operation) {
        List<String> steps = new ArrayList<>();
        settlement.get("operations").forEach(each -> {
            if (operation.toString().equals(each.path("operationId").asString(null))) {
                String creditedTo = each.path("creditedTo").asString(null);
                steps.add(each.get("type").asString() + (creditedTo == null ? "" : " to " + creditedTo));
            }
        });
        return steps;
    }

    private static void category(JsonNode settlement, String pointer, long count, long amount) {
        assertThat(settlement.at(pointer + "/count").asLong())
                .as(pointer + " count")
                .isEqualTo(count);
        assertThat(settlement.at(pointer + "/amount").asLong())
                .as(pointer + " amount")
                .isEqualTo(amount);
    }

    @Test
    void aPayoutPaidRejectedReturnedOrCancelledShowsEachStepAndTheMoneyBackInTheWallet() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestBank bank = TestApplication.bean(TestBank.class);
        Merchant merchant = merchant(organization);
        organization.fund(merchant.wallet(), 460_000L);
        UUID paid = payout(api, merchant, 100_000L);
        UUID rejected = payout(api, merchant, 110_000L);
        UUID returned = payout(api, merchant, 120_000L);
        UUID cancelled = payout(api, merchant, 130_000L);
        api.post("/api/v1/payouts/" + cancelled + "/cancel", null).expect(200);
        api.post("/api/v1/payouts/batches", null).expect(201);
        Jobs.exchangeWithTheBank();
        // The participant the organization enrolled as, once it took part in an exchange.
        String participant = TestApplication.bean(TestRail.class).participantOf(organization.id);
        BankMessages.Transaction toReject =
                bank.transactionOf(participant, rejected).orElseThrow();
        BankMessages.Transaction toReturn =
                bank.transactionOf(participant, returned).orElseThrow();
        bank.report(fileOf(bank, participant, toReject), Map.of(toReject.endToEndId(), "AC01"));
        Jobs.exchangeWithTheBank();
        bank.returnPaid(
                participant,
                List.of(new BankMessages.Returned(
                        toReturn.instructionId(), toReturn.endToEndId(), toReturn.amount(), "AC04")));
        Jobs.exchangeWithTheBank();

        JsonNode settlement = settlement(api, merchant);
        assertThat(stepsOf(settlement, paid)).containsExactlyInAnyOrder("payout_requested", "payout_paid");
        assertThat(stepsOf(settlement, rejected))
                .containsExactlyInAnyOrder("payout_requested", "payout_rejected to wallet");
        assertThat(stepsOf(settlement, returned))
                .containsExactlyInAnyOrder("payout_requested", "payout_paid", "payout_returned to wallet");
        assertThat(stepsOf(settlement, cancelled))
                .containsExactlyInAnyOrder("payout_requested", "payout_cancelled to wallet");
        category(settlement, "/payouts/requested", 4, 460_000L);
        category(settlement, "/payouts/cancelled", 1, 130_000L);
        category(settlement, "/payouts/paid", 2, 220_000L);
        category(settlement, "/payouts/rejected", 1, 110_000L);
        category(settlement, "/payouts/rejectedToWallet", 1, 110_000L);
        category(settlement, "/payouts/returned", 1, 120_000L);
        category(settlement, "/payouts/returnedToWallet", 1, 120_000L);
        category(settlement, "/otherCredits", 1, 460_000L);
        assertThat(settlement.get("added").asLong()).isEqualTo(460_000L + 130_000L + 110_000L + 120_000L);
        assertThat(settlement.get("subtracted").asLong()).isEqualTo(460_000L);
        assertThat(settlement.get("closingBalance").asLong()).isEqualTo(360_000L);
        Invariants.hold(organization.id);
    }

    /**
     * The payouts took all the wallet's money, the merchant closed it, and only then did the bank answer: the money of
     * the rejected payout and of the returned one went back to payouts to return (2700), not to the closed wallet, and
     * the settlement shows those steps without any effect on the wallet. So does the step of a payout still waiting when
     * the wallet closed and cancelled afterwards, which no line of the wallet shows.
     */
    @Test
    void aPayoutAnsweredAfterItsWalletClosedShowsItsMoneyGoneBackToPayoutsToReturn() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestBank bank = TestApplication.bean(TestBank.class);
        Merchant merchant = merchant(organization);
        organization.fund(merchant.wallet(), 400_000L);
        UUID rejected = payout(api, merchant, 150_000L);
        UUID returned = payout(api, merchant, 150_000L);
        api.post("/api/v1/payouts/batches", null).expect(201);
        Jobs.exchangeWithTheBank();
        String participant = TestApplication.bean(TestRail.class).participantOf(organization.id);
        // Requested after the cut, so still waiting when the wallet closes, and cancelled once it is closed.
        UUID cancelled = payout(api, merchant, 100_000L);
        api.post("/api/v1/wallets/" + merchant.wallet().id() + "/close", null).expect(200);
        api.post("/api/v1/payouts/" + cancelled + "/cancel", null).expect(200);
        BankMessages.Transaction toReject =
                bank.transactionOf(participant, rejected).orElseThrow();
        BankMessages.Transaction toReturn =
                bank.transactionOf(participant, returned).orElseThrow();
        bank.report(fileOf(bank, participant, toReject), Map.of(toReject.endToEndId(), "AC04"));
        Jobs.exchangeWithTheBank();
        bank.returnPaid(
                participant,
                List.of(new BankMessages.Returned(
                        toReturn.instructionId(), toReturn.endToEndId(), toReturn.amount(), "AC04")));
        Jobs.exchangeWithTheBank();

        JsonNode settlement = settlement(api, merchant);
        assertThat(stepsOf(settlement, rejected))
                .containsExactlyInAnyOrder("payout_requested", "payout_rejected to payouts_to_return");
        assertThat(stepsOf(settlement, returned))
                .containsExactlyInAnyOrder("payout_requested", "payout_paid", "payout_returned to payouts_to_return");
        assertThat(stepsOf(settlement, cancelled))
                .as("a payout cancelled once its wallet closed shows where its request ended")
                .containsExactlyInAnyOrder("payout_requested", "payout_cancelled to payouts_to_return");
        category(settlement, "/payouts/requested", 3, 400_000L);
        category(settlement, "/payouts/cancelled", 0, 0L);
        category(settlement, "/payouts/paid", 1, 150_000L);
        category(settlement, "/payouts/rejected", 1, 150_000L);
        category(settlement, "/payouts/rejectedToWallet", 0, 0L);
        category(settlement, "/payouts/returned", 1, 150_000L);
        category(settlement, "/payouts/returnedToWallet", 0, 0L);
        assertThat(settlement.get("closingBalance").asLong()).isZero();
        settlement.get("operations").forEach(each -> {
            if ("payouts_to_return".equals(each.path("creditedTo").asString(null))) {
                assertThat(each.get("walletEffect").asLong())
                        .as("money given back elsewhere does not move the wallet: " + each)
                        .isZero();
            }
        });
        Invariants.hold(organization.id);
    }

    /** A payment returned whole takes back from the merchant what it had kept; a refund takes what it refunds. */
    @Test
    void aPaymentReturnedWholeAndARefundShowAsTheirOwnSubtractions() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        Merchant merchant = merchant(organization);
        String key = Scenario.mobileKey(api, merchant.wallet());
        UUID returnedPayment = Scenario.pay(api, key, 60_000L);
        UUID refundedPayment = Scenario.pay(api, key, 80_000L);
        api.post(
                        "/api/v1/payments/" + returnedPayment + "/return",
                        Map.of("reason", "requested_by_holder"),
                        Keys.fresh())
                .expect(200);
        UUID refund = api.post(
                        "/api/v1/payments/" + refundedPayment + "/refunds",
                        Map.of("amount", 30_000, "reason", "goods_returned"),
                        Keys.fresh())
                .expect(201)
                .id();

        JsonNode settlement = settlement(api, merchant);
        JsonNode returnOperation = operation(settlement, "return");
        assertThat(returnOperation.get("paymentId").asString()).isEqualTo(returnedPayment.toString());
        assertThat(returnOperation.get("gross").asLong())
                .as("the payment's amount")
                .isEqualTo(60_000L);
        assertThat(-returnOperation.get("walletEffect").asLong())
                .as("a return takes back what the payment left in the wallet, its charges undone")
                .isEqualTo(kept(settlement, returnedPayment));
        category(settlement, "/returns", 1, kept(settlement, returnedPayment));
        assertThat(stepsOf(settlement, refund)).containsExactly("refund");
        assertThat(operation(settlement, "refund").get("paymentId").asString()).isEqualTo(refundedPayment.toString());
        category(settlement, "/refunds", 1, 30_000L);
        assertThat(settlement.at("/payments/count").asLong()).isEqualTo(2);
        assertThat(settlement.at("/payments/gross").asLong()).isEqualTo(140_000L);
        assertThat(settlement.get("closingBalance").asLong())
                .as("what the refunded payment left in the wallet, less its refund")
                .isEqualTo(kept(settlement, refundedPayment) - 30_000L);
        Invariants.hold(organization.id);
    }

    @Test
    void theSettlementOfACustomersWalletIsRefused() {
        TestOrg organization = TestOrg.create();
        Api.Reply reply =
                organization.api().get("/api/v1/reports/merchant-settlement" + query(organization.wallet("customer")));
        assertThat(reply.status()).as(reply.text()).isEqualTo(422);
        assertThat(reply.problem()).isEqualTo("wallet-not-a-merchant");
    }

    /** What the payment's own operation says the wallet kept of it: its net. */
    private static long kept(JsonNode settlement, UUID payment) {
        for (JsonNode each : settlement.get("operations")) {
            if ("payment".equals(each.get("type").asString())
                    && payment.toString().equals(each.get("paymentId").asString())) {
                return each.get("walletEffect").asLong();
            }
        }
        throw new AssertionError("The settlement has no operation of the payment " + payment);
    }

    private static JsonNode operation(JsonNode settlement, String type) {
        for (JsonNode each : settlement.get("operations")) {
            if (type.equals(each.get("type").asString())) {
                return each;
            }
        }
        throw new AssertionError("The settlement has no operation of type " + type + ": " + settlement);
    }
}
