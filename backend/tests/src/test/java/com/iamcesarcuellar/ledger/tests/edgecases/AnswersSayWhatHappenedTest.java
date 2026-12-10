package com.iamcesarcuellar.ledger.tests.edgecases;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Invariants;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.Scenario;
import com.iamcesarcuellar.ledger.testing.Synthetic;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import com.iamcesarcuellar.ledger.testing.TestRail;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * Answers that say what happened on every path that gives them (ADR 295): a document's number pointed at where the
 * request carried it; a key already the asking wallet's, said so; every 401 with its challenge; a webhook's body checked
 * as declared; the trial balance's currency read in any case; and a cut of payouts with nothing requested, which asks
 * the simulator nothing. And, as the API's document declares (ADR 297), a key and a payout destination created without a
 * Location, since no route reads one alone. Each failed before its change.
 */
@Tag("edge-cases")
class AnswersSayWhatHappenedTest {

    @Test
    void aWalletsHolderDocumentThatIsNotValidIsPointedAtWhereTheRequestCarriedIt() {
        TestOrg organization = TestOrg.create();
        Api.Reply refused = organization
                .api()
                .post(
                        "/api/v1/wallets",
                        Map.of(
                                "holder",
                                Map.of(
                                        "kind",
                                        "customer",
                                        "externalReference",
                                        "CUS-" + UUID.randomUUID().toString().substring(0, 12),
                                        "name",
                                        "Synthetic holder with a document",
                                        "document",
                                        Map.of("type", "cc", "number", "0123")),
                                "currency",
                                "COP"));
        assertThat(refused.status()).as(refused.text()).isEqualTo(422);
        assertThat(refused.problem()).isEqualTo("document-invalid");
        assertThat(refused.string("/pointer")).isEqualTo("#/holder/document/number");
    }

    @Test
    void aKeyAlreadyRegisteredToTheAskingWalletIsSaidToBeItsOwn() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        String value = Scenario.mobileKey(api, wallet);
        Api.Reply refused = api.post(
                "/api/v1/wallets/" + wallet.id() + "/payment-keys",
                Map.of("type", "mobile", "value", value),
                Keys.fresh());
        assertThat(refused.status()).as(refused.text()).isEqualTo(409);
        assertThat(refused.problem()).isEqualTo("key-already-registered");
        assertThat(refused.string("/walletId")).isEqualTo(wallet.id().toString());
        assertThat(refused.string("/detail")).isEqualTo("That mobile key is already registered to this wallet.");
    }

    @Test
    void aSignInWithTheWrongPasswordCarriesTheApisChallenge() {
        TestOrg organization = TestOrg.create();
        Api browser = Api.anonymous();
        browser.get("/api/v1/auth/csrf").expect(204);
        Api.Reply refused = browser.post(
                "/api/v1/auth/login",
                Map.of("email", organization.ownerEmail(), "password", "not-the-synthetic-password"));
        assertThat(refused.status()).as(refused.text()).isEqualTo(401);
        assertThat(refused.problem()).isEqualTo("invalid-credentials");
        assertThat(refused.headers().firstValue("WWW-Authenticate")).hasValue("Bearer realm=\"payments-ledger\"");
    }

    @Test
    void aWebhookWithoutTheFieldsItsDocumentRequiresIsAnInvalidRequest() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        Map<String, Object> complete = Map.of(
                "url",
                "http://127.0.0.1:9/hook",
                "description",
                "Synthetic destination of the tests",
                "eventTypes",
                List.of("payment.completed"));
        for (String missing : List.of("url", "description", "eventTypes")) {
            Map<String, Object> body = new java.util.HashMap<>(complete);
            body.remove(missing);
            Api.Reply refused = api.post("/api/v1/webhooks", body, Keys.fresh());
            assertThat(refused.status()).as(missing + " → " + refused.text()).isEqualTo(400);
            assertThat(refused.problem()).as(missing).isEqualTo("invalid-request");
            assertThat(refused.json().at("/errors/0/pointer").asString()).isEqualTo("#/" + missing);
        }
        assertThat(api.get("/api/v1/webhooks").expect(200).at("/items").size())
                .as("nothing was created")
                .isZero();
    }

    @Test
    void theTrialBalanceReadsItsCurrencyInAnyCase() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        organization.fund(organization.wallet("customer"), 12_000L);
        String from = "&from=" + TestApplication.CLOCK.instant().minus(java.time.Duration.ofDays(1));
        JsonNode upper = api.get("/api/v1/reports/trial-balance?currency=COP" + from)
                .expect(200)
                .json();
        JsonNode lower = api.get("/api/v1/reports/trial-balance?currency=cop" + from)
                .expect(200)
                .json();
        assertThat(lower.get("currency").asString()).isEqualTo("COP");
        assertThat(lower.get("rows")).isEqualTo(upper.get("rows"));
        assertThat(lower.get("balanced").asBoolean()).isTrue();
    }

    @Test
    void aKeyAndAPayoutDestinationAreCreatedWithoutAPathThatNoRouteReads() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet customer = organization.wallet("customer");
        Api.Reply key = api.post(
                "/api/v1/wallets/" + customer.id() + "/payment-keys",
                Map.of("type", "mobile", "value", Synthetic.mobile()),
                Keys.fresh());
        assertThat(key.status()).as(key.text()).isEqualTo(201);
        assertThat(key.headers().firstValue("Location"))
                .as("no route reads one key: the wallet's list does")
                .isEmpty();
        TestOrg.Wallet merchant = organization.wallet("merchant");
        api.put(
                        "/api/v1/wallets/" + merchant.id() + "/holder/document",
                        Map.of("type", "cc", "number", Synthetic.document()))
                .expect(200);
        Api.Reply destination = api.post(
                "/api/v1/wallets/" + merchant.id() + "/payout-destinations",
                Map.of("bankCode", "9001", "accountType", "savings", "accountNumber", "1234567890"),
                Keys.fresh());
        assertThat(destination.status()).as(destination.text()).isEqualTo(201);
        assertThat(destination.headers().firstValue("Location"))
                .as("no route reads one destination: the wallet's list does")
                .isEmpty();
    }

    @Test
    void aCutOfPayoutsWithNothingRequestedAsksTheSimulatorNothing() {
        TestOrg organization = TestOrg.create();
        Api.Reply cut = organization.api().post("/api/v1/payouts/batches", null);
        assertThat(cut.status()).as(cut.text()).isEqualTo(200);
        assertThat(cut.json().at("/items").size()).isZero();
        assertThat(TestApplication.bean(TestRail.class).participantOf(organization.id))
                .as("the organization was not enrolled at the simulator for a cut that had nothing to send")
                .isNull();
        Invariants.hold(organization.id);
    }
}
