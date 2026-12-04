package com.iamcesarcuellar.ledger.tests.stack;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.identity.security.SampleAccountsGuard;
import com.iamcesarcuellar.ledger.testing.Api;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The demo's sample accounts, which the stack under test has from its demo data as a local stack does, keep the password
 * the demo publishes (ADR 160, 205): signed in with it, a sample account is refused its change, and still signs in with
 * it afterwards.
 */
@Tag("stack")
class SampleAccountsTest {

    private static final String DEMO_PASSWORD = "password";

    @Test
    void aSampleAccountKeepsTheDemosPassword() {
        String sample = SampleAccountsGuard.SAMPLE_ACCOUNTS.getLast();
        Api session = signedIn(sample);
        Api.Reply refused = session.put(
                "/api/v1/me/password",
                Map.of("currentPassword", DEMO_PASSWORD, "newPassword", "a new phrase of several synthetic words"));
        assertThat(refused.status()).as(refused.text()).isEqualTo(403);
        assertThat(refused.problem()).isEqualTo("sample-account");
        signedIn(sample).get("/api/v1/me").expect(200);
    }

    private static Api signedIn(String email) {
        Api browser = Api.anonymous();
        browser.get("/api/v1/auth/csrf").expect(204);
        browser.post("/api/v1/auth/login", Map.of("email", email, "password", DEMO_PASSWORD))
                .expect(200);
        return browser;
    }
}
