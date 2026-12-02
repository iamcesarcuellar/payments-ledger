package com.iamcesarcuellar.ledger.tests.edgecases;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.identity.Role;
import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.Scenario;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import com.iamcesarcuellar.ledger.testing.TestRailDesk;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Every problem type of docs/api/problems.md is provoked at least once by the tests (ADR 142); these are the ones no
 * other test reached, or reached only by chance, each provoked the way a client meets it, one test per type.
 */
@Tag("edge-cases")
class DocumentedProblemsTest {

    /** The reply is that problem, with that status. */
    private static void refused(Api.Reply reply, int status, String problem) {
        assertThat(reply.status()).as(reply.text()).isEqualTo(status);
        assertThat(reply.problem()).as(reply.text()).isEqualTo(problem);
    }

    /** A browser before signing in, with its CSRF cookie. */
    private static Api browser() {
        Api browser = Api.anonymous();
        browser.get("/api/v1/auth/csrf").expect(204);
        return browser;
    }

    private static String email() {
        return "person-" + UUID.randomUUID() + "@example.test";
    }

    @Test
    void anEmailRegisteredAlreadyIsRefused() {
        String email = email();
        Map<String, Object> registration = Map.of(
                "email",
                email,
                "displayName",
                "Synthetic person",
                "password",
                TestOrg.PASSWORD,
                "organizationName",
                "Synthetic organization");
        browser().post("/api/v1/auth/register", registration).expect(201);
        refused(browser().post("/api/v1/auth/register", registration), 409, "email-already-registered");
    }

    /** A registration with that password, from a browser of its own. */
    private static Api.Reply registerWith(String password) {
        return browser()
                .post(
                        "/api/v1/auth/register",
                        Map.of(
                                "email",
                                email(),
                                "displayName",
                                "Synthetic person",
                                "password",
                                password,
                                "organizationName",
                                "Synthetic organization"));
    }

    /** 129 characters, one more than a password may have (ADR 157), each of two bytes in UTF-8. */
    @Test
    void aPasswordLongerThanItsLimitIsRefused() {
        refused(registerWith("ñ".repeat(129)), 400, "password-too-long");
    }

    /** Fourteen characters, one fewer than a password needs (ADR 157). */
    @Test
    void aPasswordShorterThanItsLimitIsRefused() {
        refused(registerWith("fourteen chars"), 400, "password-too-short");
    }

    /** One of the passwords people use most, written twice, is long enough and still refused (ADR 157). */
    @Test
    void aCommonPasswordIsRefused() {
        refused(registerWith("passwordpassword"), 400, "password-too-common");
    }

    @Test
    void aWrongPasswordIsRefusedWithoutSayingWhichPartWasWrong() {
        String email = email();
        browser()
                .post(
                        "/api/v1/auth/register",
                        Map.of(
                                "email",
                                email,
                                "displayName",
                                "Synthetic person",
                                "password",
                                TestOrg.PASSWORD,
                                "organizationName",
                                "Synthetic organization"))
                .expect(201);
        refused(
                browser().post("/api/v1/auth/login", Map.of("email", email, "password", "not-the-password")),
                401,
                "invalid-credentials");
    }

    @Test
    void aRequestOfAnOrganizationWithoutItsHeaderIsRefused() {
        TestOrg organization = TestOrg.create();
        refused(organization.owner().in(null).get("/api/v1/wallets"), 400, "organization-required");
    }

    @Test
    void anAddressInvitedTwiceIsRefusedTheSecondTime() {
        TestOrg organization = TestOrg.create();
        Map<String, Object> invitation = Map.of("email", email(), "role", "viewer");
        organization
                .owner()
                .post("/api/v1/organization/invitations", invitation)
                .expect(201);
        refused(organization.owner().post("/api/v1/organization/invitations", invitation), 409, "already-invited");
    }

    @Test
    void theAddressOfAMemberIsNotInvited() {
        TestOrg organization = TestOrg.create();
        TestOrg.Person member = organization.memberPerson(Role.VIEWER);
        refused(
                organization
                        .owner()
                        .post("/api/v1/organization/invitations", Map.of("email", member.email(), "role", "admin")),
                409,
                "already-a-member");
    }

    @Test
    void anInvitationThatIsNotOpenCannotBeCancelled() {
        TestOrg organization = TestOrg.create();
        refused(
                organization.owner().delete("/api/v1/organization/invitations/" + UUID.randomUUID()),
                404,
                "invitation-not-found");
    }

    /** An admin manages tokens but not the ownership: nobody gives a token what their own role does not grant. */
    @Test
    void aTokenWithAPermissionItsCreatorDoesNotHoldIsRefused() {
        TestOrg organization = TestOrg.create();
        Api admin = organization.member(Role.ADMIN);
        refused(
                admin.post(
                        "/api/v1/organization/tokens",
                        Map.of("name", "Synthetic token", "scopes", List.of("ownership.manage")),
                        Keys.fresh()),
                403,
                "token-scope-not-held");
    }

    /**
     * The shared scenario's second difference has an adjustment its operator proposed, waiting for its decision. Its API
     * token asks here: the people's sessions of the scenario end as the tests' clock moves, a token does not.
     */
    @Test
    void anAdjustmentIsNotProposedWhileAnotherWaitsForItsDecision() {
        Scenario scenario = Scenario.full();
        refused(
                scenario.org
                        .api()
                        .post(
                                "/api/v1/reconciliation/differences/" + scenario.id("difference") + "/adjustments",
                                Map.of("note", "Another way to adjust it"),
                                Keys.fresh()),
                409,
                "adjustment-pending");
    }

    /** The token is not the operator who proposed the adjustment. */
    @Test
    void onlyWhoeverProposedAnAdjustmentWithdrawsIt() {
        Scenario scenario = Scenario.full();
        refused(
                scenario.org
                        .api()
                        .post(
                                "/api/v1/reconciliation/adjustments/" + scenario.id("pendingResolution") + "/withdraw",
                                null,
                                Keys.fresh()),
                403,
                "not-the-proposer");
    }

    @Test
    void anEntryAPaymentRecordedIsNotReversedByHand() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID payment = Scenario.pay(api, Scenario.mobileKey(api, organization.wallet("customer")), 25_000);
        String entry = api.get("/api/v1/payments/" + payment).expect(200).string("/entryId");
        refused(api.post("/api/v1/entries/" + entry + "/reverse", null, Keys.fresh()), 409, "entry-from-operation");
    }

    /** Provoked here on purpose: elsewhere only a race provokes it, and only when the race goes one way. */
    @Test
    void aPaymentReturnedAlreadyIsNotReturnedAgain() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID payment = Scenario.pay(api, Scenario.mobileKey(api, organization.wallet("customer")), 30_000);
        api.post("/api/v1/payments/" + payment + "/return", Map.of("reason", "requested_by_holder"), Keys.fresh())
                .expect(200);
        refused(
                api.post(
                        "/api/v1/payments/" + payment + "/return",
                        Map.of("reason", "requested_by_holder"),
                        Keys.fresh()),
                409,
                "payment-already-returned");
    }

    /**
     * Provoked here on purpose: elsewhere only chance provokes it, a refund that races a return and loses, or a mix of
     * operations whose seed refunds a payment after returning it.
     */
    @Test
    void aPaymentReturnedIsNotRefunded() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID payment = Scenario.pay(api, Scenario.mobileKey(api, organization.wallet("customer")), 30_000);
        api.post("/api/v1/payments/" + payment + "/return", Map.of("reason", "requested_by_holder"), Keys.fresh())
                .expect(200);
        Api.Reply reply = api.post(
                "/api/v1/payments/" + payment + "/refunds",
                Map.of("amount", 10_000, "reason", "goods_returned"),
                Keys.fresh());
        refused(reply, 409, "payment-not-refundable");
        assertThat(reply.string("/reason")).isEqualTo("returned");
        assertThat(reply.string("/paymentId")).isEqualTo(payment.toString());
    }

    /** Provoked here on purpose: elsewhere only chance provokes it, a return that races a refund and loses. */
    @Test
    void aPaymentWithARefundIsNotReturnedWhole() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID payment = Scenario.pay(api, Scenario.mobileKey(api, organization.wallet("customer")), 30_000);
        api.post(
                        "/api/v1/payments/" + payment + "/refunds",
                        Map.of("amount", 10_000, "reason", "goods_returned"),
                        Keys.fresh())
                .expect(201);
        Api.Reply reply = api.post(
                "/api/v1/payments/" + payment + "/return", Map.of("reason", "requested_by_holder"), Keys.fresh());
        refused(reply, 409, "payment-has-refunds");
        assertThat(reply.string("/paymentId")).isEqualTo(payment.toString());
    }

    /** Provoked here on purpose: elsewhere only the refunds a seed draws as more than is left provoke it. */
    @Test
    void aRefundOfMoreThanIsLeftIsRefused() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID payment = Scenario.pay(api, Scenario.mobileKey(api, organization.wallet("customer")), 30_000);
        api.post(
                        "/api/v1/payments/" + payment + "/refunds",
                        Map.of("amount", 20_000, "reason", "goods_returned"),
                        Keys.fresh())
                .expect(201);
        Api.Reply reply = api.post(
                "/api/v1/payments/" + payment + "/refunds",
                Map.of("amount", 15_000, "reason", "goods_returned"),
                Keys.fresh());
        refused(reply, 409, "refund-exceeds-payment");
        assertThat(reply.number("/refundable")).isEqualTo(10_000);
    }

    @Test
    void aHoldARefundPlacedIsNotReleasedByHand() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID payment = Scenario.pay(api, Scenario.mobileKey(api, organization.wallet("customer")), 25_000);
        String hold = api.post(
                        "/api/v1/payments/" + payment + "/refunds",
                        Map.of("amount", 20_000, "reason", "goods_returned"),
                        Keys.fresh())
                .expect(201)
                .string("/holdId");
        refused(api.post("/api/v1/holds/" + hold + "/release", null), 409, "hold-from-operation");
    }

    @Test
    void aDocumentAnotherHolderOfTheOrganizationHasIsRefused() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        Map<String, String> document = Map.of("type", "cc", "number", "9990000123");
        api.put("/api/v1/wallets/" + organization.wallet("customer").id() + "/holder/document", document)
                .expect(200);
        refused(
                api.put("/api/v1/wallets/" + organization.wallet("customer").id() + "/holder/document", document),
                409,
                "holder-document-taken");
    }

    @Test
    void aWithholdingSummaryOfAMerchantWithoutItsDocumentIsRefused() {
        TestOrg organization = TestOrg.create();
        refused(
                organization
                        .api()
                        .get("/api/v1/reports/withholding-summary?walletId="
                                + organization.wallet("merchant").id() + "&year=2026"),
                422,
                "merchant-document-required");
    }

    @Test
    void aPayoutDestinationOfAHolderWithoutItsDocumentIsRefused() {
        TestOrg organization = TestOrg.create();
        refused(
                organization
                        .api()
                        .post(
                                "/api/v1/wallets/"
                                        + organization.wallet("customer").id() + "/payout-destinations",
                                Map.of("bankCode", "9001", "accountType", "savings", "accountNumber", "1234567890"),
                                Keys.fresh()),
                422,
                "payout-destination-document-required");
    }

    /** The shared scenario's paid payout went through a batch and the bank long ago. */
    @Test
    void aPayoutABatchTookIsNotCancelled() {
        Scenario scenario = Scenario.full();
        refused(
                scenario.org.api().post("/api/v1/payouts/" + scenario.id("paidPayout") + "/cancel", null),
                409,
                "payout-not-cancellable");
    }

    @Test
    void withholdingRatesThatWouldAddUpToMoreThanTheWholeAreRefused() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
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
        api.post(
                        "/api/v1/pricing/withholdings",
                        Map.of(
                                "tax",
                                "income",
                                "name",
                                "Synthetic income withholding",
                                "rate",
                                60_000,
                                "enabled",
                                true),
                        Keys.fresh())
                .expect(201);
        refused(
                api.post(
                        "/api/v1/pricing/withholdings",
                        Map.of("tax", "ica", "name", "Synthetic ICA withholding", "rate", 50_000, "enabled", true),
                        Keys.fresh()),
                422,
                "withholding-rates-exceed-total");
    }

    /** Signed as a participant the ledger does not know. */
    @Test
    void aRailMessageWithoutTheSignatureOfAParticipantIsRefused() {
        refused(
                TestRailDesk.postAsStranger(
                        "999999", "/rail/v1/transfers", "<Document/>".getBytes(StandardCharsets.UTF_8)),
                401,
                "rail-signature-invalid");
    }
}
