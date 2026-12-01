package com.iamcesarcuellar.ledger.tests.concurrency;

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
 * One idempotency key from many threads at once (ADR 24): an entry, a hold and a wallet, each sent by every thread
 * at the same moment with the same key and body, have one effect, and every thread gets the same answer, byte for byte.
 */
@Tag("concurrency")
class SameKeyConcurrencyTest {

    @Test
    void oneKeyFromManyThreadsAtOnceHasOneEffectAndOneAnswer() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        organization.fund(wallet, 100_000_000L);
        int threads = Concurrency.threads(32, 64);
        for (int round = 1; round <= Concurrency.rounds(); round++) {
            for (String kind : List.of("entry", "hold", "wallet")) {
                String key = Keys.fresh();
                Object body = switch (kind) {
                    case "entry" ->
                        TestOrg.entryBody("Same key", organization.account("payout_bank"), wallet.accountId(), 12_345);
                    case "hold" ->
                        Map.of(
                                "accountId",
                                wallet.accountId(),
                                "amount",
                                777,
                                "currency",
                                "COP",
                                "description",
                                "Same key",
                                "expiresIn",
                                3600);
                    default ->
                        Map.of(
                                "holder",
                                Map.of(
                                        "kind",
                                        "customer",
                                        "externalReference",
                                        "SAME-" + key.substring(5, 25),
                                        "name",
                                        "Synthetic holder"),
                                "currency",
                                "COP");
                };
                String path = kind.equals("entry")
                        ? "/api/v1/entries"
                        : kind.equals("hold") ? "/api/v1/holds" : "/api/v1/wallets";
                Footprint before = Footprint.of(organization.id);
                long walletsBefore = wallets(organization);
                List<Api.Reply> replies = Concurrency.round(
                        "one key from many threads",
                        threads,
                        threads,
                        number -> Concurrency.noServerError(
                                api.request("POST", path).body(body).key(key).send(), kind));
                Api.Reply first = replies.getFirst();
                assertThat(first.status()).as(kind + " → " + first.text()).isEqualTo(201);
                for (Api.Reply reply : replies) {
                    assertThat(reply.status()).as(kind).isEqualTo(201);
                    assertThat(reply.bytes())
                            .as(kind + ": every thread gets the same answer")
                            .isEqualTo(first.bytes());
                }
                assertThat(replies.stream().filter(reply -> !reply.replayed()).count())
                        .as(kind + " executed once")
                        .isEqualTo(1);
                Footprint after = Footprint.of(organization.id);
                switch (kind) {
                    case "entry" ->
                        assertThat(after.entries() - before.entries()).isEqualTo(1);
                    case "hold" -> assertThat(after.holds() - before.holds()).isEqualTo(1);
                    default -> assertThat(wallets(organization) - walletsBefore).isEqualTo(1);
                }
            }
            Invariants.hold(organization.id);
        }
    }

    private static long wallets(TestOrg organization) {
        return TestApplication.jdbc()
                .sql("SELECT count(*) FROM accounts.wallets WHERE organization_id = :org")
                .param("org", organization.id)
                .query(Long.class)
                .single();
    }
}
