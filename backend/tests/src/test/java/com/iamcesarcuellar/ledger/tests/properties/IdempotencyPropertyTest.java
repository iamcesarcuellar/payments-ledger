package com.iamcesarcuellar.ledger.tests.properties;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Footprint;
import com.iamcesarcuellar.ledger.testing.Invariants;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.Property;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Idempotency (ADR 24): for any write repeated any number of times with the same key and the same body, one effect
 * and the same answer, byte for byte, every repetition marked as a replay; the same key with another body, a conflict
 * (422 idempotency-key-reused) and no effect; and a key outside the documented shape, refused before anything runs.
 */
@Tag("properties")
class IdempotencyPropertyTest {

    /** One write, how many times it is sent, and how its body is told apart for the second try. */
    record Write(String kind, long amount, int repeats, String key, boolean malformedKey) {
        @Override
        public String toString() {
            return kind + " of " + amount + " sent " + repeats + " times with key " + key;
        }
    }

    private static final List<String> MALFORMED =
            List.of("short", "has space in it", "slash/not/allowed", "bad%key!sign", "x".repeat(129));

    @Test
    void theSameKeyAndBodyHaveOneEffectAndOneAnswerAndAnotherBodyIsAConflict() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        organization.fund(wallet, 900_000_000L);
        UUID bank = organization.account("payout_bank");
        Property.of("repeated writes", IdempotencyPropertyTest::write)
                .cases(60, 600)
                .invalidWhen(Write::malformedKey)
                .check(write -> {
                    Footprint before = Footprint.of(organization.id);
                    long walletsBefore = wallets(organization.id);
                    if (write.malformedKey()) {
                        Api.Reply refused = send(api, write, wallet, bank, write.amount());
                        assertThat(refused.status()).as(refused.text()).isEqualTo(400);
                        assertThat(refused.problem()).isEqualTo("idempotency-key-invalid");
                        assertThat(Footprint.of(organization.id)).isEqualTo(before);
                        return;
                    }
                    Api.Reply first = send(api, write, wallet, bank, write.amount());
                    assertThat(first.status()).as(first.text()).isIn(200, 201);
                    assertThat(first.replayed()).isFalse();
                    for (int repeat = 1; repeat < write.repeats(); repeat++) {
                        Api.Reply again = send(api, write, wallet, bank, write.amount());
                        assertThat(again.status()).isEqualTo(first.status());
                        assertThat(again.bytes())
                                .as("the same answer, byte for byte")
                                .isEqualTo(first.bytes());
                        assertThat(again.replayed()).isTrue();
                    }
                    Footprint after = Footprint.of(organization.id);
                    assertEffectOnce(write, before, after, walletsBefore, wallets(organization.id));
                    Api.Reply conflict = send(api, write, wallet, bank, write.amount() + 1);
                    assertThat(conflict.status()).as(conflict.text()).isEqualTo(422);
                    assertThat(conflict.problem()).isEqualTo("idempotency-key-reused");
                    assertThat(Footprint.of(organization.id))
                            .as("the conflict changed nothing")
                            .isEqualTo(after);
                });
        Invariants.hold(organization.id);
    }

    private static void assertEffectOnce(
            Write write, Footprint before, Footprint after, long walletsBefore, long walletsAfter) {
        switch (write.kind()) {
            case "entry" -> {
                assertThat(after.entries() - before.entries())
                        .as("entries made")
                        .isEqualTo(1);
                assertThat(after.holds()).isEqualTo(before.holds());
            }
            case "hold" -> {
                assertThat(after.holds() - before.holds()).as("holds made").isEqualTo(1);
                assertThat(after.entries()).isEqualTo(before.entries());
            }
            case "wallet" ->
                assertThat(walletsAfter - walletsBefore).as("wallets made").isEqualTo(1);
            default -> throw new IllegalStateException(write.kind());
        }
        assertThat(after.keys() - before.keys()).as("keys kept").isEqualTo(1);
    }

    private static Api.Reply send(Api api, Write write, TestOrg.Wallet wallet, UUID bank, long amount) {
        Object body = switch (write.kind()) {
            case "entry" -> TestOrg.entryBody("Idempotent entry", bank, wallet.accountId(), amount);
            case "hold" ->
                Map.of(
                        "accountId",
                        wallet.accountId(),
                        "amount",
                        amount,
                        "currency",
                        "COP",
                        "description",
                        "Idempotent hold",
                        "expiresIn",
                        3600);
            case "wallet" ->
                Map.of(
                        "holder",
                        Map.of(
                                "kind",
                                "customer",
                                "externalReference",
                                "IDEM-"
                                        + write.key()
                                                .substring(
                                                        Math.max(0, write.key().length() - 40)) + "-" + amount,
                                "name",
                                "Synthetic holder"),
                        "currency",
                        "COP");
            default -> throw new IllegalStateException(write.kind());
        };
        String path = write.kind().equals("entry")
                ? "/api/v1/entries"
                : write.kind().equals("hold") ? "/api/v1/holds" : "/api/v1/wallets";
        return api.request("POST", path).body(body).key(write.key()).send();
    }

    private static long wallets(UUID organizationId) {
        return TestApplication.jdbc()
                .sql("SELECT count(*) FROM accounts.wallets WHERE organization_id = :org")
                .param("org", organizationId)
                .query(Long.class)
                .single();
    }

    private static Write write(SplittableRandom random) {
        String kind = Property.pick(random, List.of("entry", "hold", "wallet"));
        boolean malformed = random.nextInt(8) == 0;
        String key = malformed
                ? Property.pick(random, MALFORMED)
                : Property.pick(
                        random,
                        Arrays.asList(
                                Keys.fresh(),
                                "k" + UUID.randomUUID().toString().replace("-", ":"),
                                "ABC.def_" + Long.toHexString(random.nextLong()),
                                "x".repeat(120) + random.nextInt(10_000_000)));
        return new Write(kind, Property.between(random, 1L, 5_000_000L), 1 + random.nextInt(6), key, malformed);
    }
}
