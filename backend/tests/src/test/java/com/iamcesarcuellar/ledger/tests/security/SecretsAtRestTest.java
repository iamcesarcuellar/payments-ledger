package com.iamcesarcuellar.ledger.tests.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.Synthetic;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import com.iamcesarcuellar.ledger.testing.TestRail;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * What the database keeps of the secrets (ADR 173, 174): those the product must read back whole, a webhook's secret and
 * an organization's key of the rail, are kept sealed by the application from the moment they exist, and open, with the
 * key of the configuration and for their own row only, to what the caller or the rail received; those that are only
 * compared, passwords, API tokens and sessions, are kept as hashes, and the database holds none of them.
 */
@Tag("security")
class SecretsAtRestTest {

    private static Map<String, Object> destination() {
        return Map.of(
                "url",
                "https://11.22.33.44/synthetic-hook",
                "description",
                "Synthetic destination of the tests",
                "eventTypes",
                List.of("payment.completed"));
    }

    private static String kept(String sql, UUID id) {
        return TestApplication.jdbc()
                .sql(sql)
                .param("id", id)
                .query(String.class)
                .single();
    }

    @Test
    void aWebhookSecretIsKeptSealedWhenItIsMadeAndWhenItIsRotated() {
        Api api = TestOrg.create().api();
        Api.Reply created =
                api.post("/api/v1/webhooks", destination(), Keys.fresh()).expect(201);
        UUID id = created.id();
        String secret = created.string("/secret");
        String sealed = kept("SELECT secret FROM webhooks.endpoints WHERE id = :id", id);
        assertThat(sealed).startsWith("v1.tests-1.").doesNotContain(secret);
        assertThat(TestApplication.LEDGER_BOX.open(sealed, "webhooks.endpoints.secret:" + id))
                .isEqualTo(secret);

        String rotated = api.post("/api/v1/webhooks/" + id + "/secret", null, Keys.fresh())
                .expect(200)
                .string("/secret");
        String resealed = kept("SELECT secret FROM webhooks.endpoints WHERE id = :id", id);
        assertThat(rotated).isNotEqualTo(secret);
        assertThat(resealed).startsWith("v1.tests-1.").doesNotContain(rotated).isNotEqualTo(sealed);
        assertThat(TestApplication.LEDGER_BOX.open(resealed, "webhooks.endpoints.secret:" + id))
                .isEqualTo(rotated);
    }

    @Test
    void eachOrganizationsKeyOfTheRailIsItsOwnKeptSealedAndSentToTheRailOnce() {
        String first = enrolledKey(TestOrg.create());
        String second = enrolledKey(TestOrg.create());
        assertThat(first).isNotEqualTo(second);
    }

    /** Enrolls the organization by registering a key of a wallet; answers the key the rail received. */
    private static String enrolledKey(TestOrg organization) {
        TestOrg.Wallet wallet = organization.wallet("merchant");
        organization
                .api()
                .post(
                        "/api/v1/wallets/" + wallet.id() + "/payment-keys",
                        Map.of("type", "mobile", "value", Synthetic.mobile()),
                        Keys.fresh())
                .expect(201);
        String sent = TestApplication.bean(TestRail.class).signingKeyOf(organization.id);
        assertThat(sent).as("32 random bytes, in Base64 for addresses").matches("[A-Za-z0-9_-]{43}");
        String sealed = kept("SELECT signing_key FROM payments.rail_keys WHERE organization_id = :id", organization.id);
        assertThat(sealed).startsWith("v1.tests-1.").doesNotContain(sent);
        assertThat(TestApplication.LEDGER_BOX.open(sealed, "payments.rail_keys.signing_key:" + organization.id))
                .isEqualTo(sent);
        return sent;
    }

    @Test
    void passwordsTokensAndSessionsAreKeptAsHashesOnly() {
        TestOrg organization = TestOrg.create();
        String token = organization
                .owner()
                .post(
                        "/api/v1/organization/tokens",
                        Map.of(
                                "name",
                                "hashes " + UUID.randomUUID().toString().substring(0, 8),
                                "scopes",
                                organization.grantableScopes().subList(0, 1)))
                .expect(201)
                .string("/secret");
        String session = organization.owner().cookie("ledger_session");
        assertThat(token).isNotBlank();
        assertThat(session).isNotBlank();

        String hash = kept("SELECT password_hash FROM identity.users WHERE id = :id", organization.ownerId);
        assertThat(hash).as("the password's hash").startsWith("{").doesNotContain(TestOrg.PASSWORD);
        // Nothing of the database holds the token or the session as they were given, in any text column of identity.
        for (String secret : List.of(token, session, TestOrg.PASSWORD)) {
            Long found = TestApplication.jdbc()
                    .sql("""
                            SELECT count(*) FROM (
                                SELECT to_jsonb(t)::text AS row FROM identity.api_tokens t
                                UNION ALL SELECT to_jsonb(s)::text FROM identity.sessions s
                                UNION ALL SELECT to_jsonb(u)::text FROM identity.users u
                            ) rows WHERE strpos(row, :secret) > 0""")
                    .param("secret", secret)
                    .query(Long.class)
                    .single();
            assertThat(found).as("rows holding a secret as it was given").isZero();
        }
    }
}
