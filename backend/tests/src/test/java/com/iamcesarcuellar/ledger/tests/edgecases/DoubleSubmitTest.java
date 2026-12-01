package com.iamcesarcuellar.ledger.tests.edgecases;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Concurrency;
import com.iamcesarcuellar.ledger.testing.Footprint;
import com.iamcesarcuellar.ledger.testing.Invariants;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The double submit: the same request twice, one after the other and at once, with a key and without one. With a key it
 * has one effect and one answer; without one, a write whose key is required is refused before anything runs, and a write
 * that names something unique (a holder's wallet) is refused the second time by that uniqueness.
 */
@Tag("edge-cases")
class DoubleSubmitTest {

    @Test
    void twiceOneAfterTheOtherWithAKeyIsOneEffectAndTheSameAnswer() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        Footprint before = Footprint.of(organization.id);
        String key = Keys.fresh();
        Object body = TestOrg.entryBody("Twice", organization.account("payout_bank"), wallet.accountId(), 1_000);
        Api.Reply first = api.post("/api/v1/entries", body, key).expect(201);
        Api.Reply second = api.post("/api/v1/entries", body, key).expect(201);
        assertThat(second.bytes()).isEqualTo(first.bytes());
        assertThat(second.replayed()).isTrue();
        assertThat(Footprint.of(organization.id).entries() - before.entries()).isEqualTo(1);
    }

    @Test
    void twiceAtOnceWithAKeyIsOneEffectAndTheSameAnswer() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        organization.fund(wallet, 100_000);
        Footprint before = Footprint.of(organization.id);
        String key = Keys.fresh();
        Object body = Map.of(
                "accountId",
                wallet.accountId(),
                "amount",
                5_000,
                "currency",
                "COP",
                "description",
                "Twice",
                "expiresIn",
                3600);
        List<Api.Reply> replies =
                Concurrency.round("a double submit at once", 2, 2, number -> api.post("/api/v1/holds", body, key));
        assertThat(replies).extracting(Api.Reply::status).containsOnly(201);
        assertThat(replies.get(0).bytes()).isEqualTo(replies.get(1).bytes());
        assertThat(Footprint.of(organization.id).holds() - before.holds()).isEqualTo(1);
        Invariants.hold(organization.id);
    }

    @Test
    void withoutAKeyAWriteThatRequiresOneIsRefusedBeforeAnythingRuns() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        Footprint before = Footprint.of(organization.id);
        Object body = TestOrg.entryBody("No key", organization.account("payout_bank"), wallet.accountId(), 1_000);
        for (Api.Reply reply : List.of(api.post("/api/v1/entries", body), api.post("/api/v1/entries", body))) {
            assertThat(reply.status()).as(reply.text()).isEqualTo(400);
            assertThat(reply.problem()).isEqualTo("idempotency-key-required");
        }
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
    }

    @Test
    void withoutAKeyTheSameWalletTwiceOneAfterTheOtherAndAtOnceIsOneWallet() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        Map<String, Object> body = Map.of(
                "holder",
                Map.of("kind", "customer", "externalReference", "TWICE-1", "name", "Synthetic holder"),
                "currency",
                "COP");
        api.post("/api/v1/wallets", body).expect(201);
        Api.Reply again = api.post("/api/v1/wallets", body);
        assertThat(again.status()).isEqualTo(409);
        assertThat(again.problem()).isEqualTo("wallet-already-exists");
        Map<String, Object> other = Map.of(
                "holder",
                Map.of("kind", "customer", "externalReference", "TWICE-2", "name", "Synthetic holder"),
                "currency",
                "COP");
        List<Api.Reply> atOnce = Concurrency.round(
                "a double submit without a key at once",
                2,
                2,
                number -> Concurrency.noServerError(api.post("/api/v1/wallets", other), "a wallet"));
        assertThat(atOnce).extracting(Api.Reply::status).containsExactlyInAnyOrder(201, 409);
        assertThat(TestApplication.jdbc()
                        .sql("SELECT count(*) FROM accounts.wallets WHERE organization_id = :org")
                        .param("org", organization.id)
                        .query(Long.class)
                        .single())
                .isEqualTo(2);
    }
}
