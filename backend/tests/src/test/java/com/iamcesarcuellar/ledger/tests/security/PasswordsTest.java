package com.iamcesarcuellar.ledger.tests.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.iamcesarcuellar.ledger.identity.security.SampleAccountsGuard;
import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/**
 * Passwords (ADR 157): at least 15 characters and at most 128, no rule of composition, and none of the passwords people
 * use most, from the list the repository carries, nor one made of the person's own address or name; new hashes are
 * Argon2id, and a hash of an older algorithm is replaced by one at the person's next sign-in. The sample accounts keep
 * their example password only on the local stack (ADR 160): anywhere else the API refuses to start while they exist.
 */
@Tag("security")
class PasswordsTest {

    private static Api.Reply register(String email, String displayName, String password) {
        Api browser = Api.anonymous();
        browser.get("/api/v1/auth/csrf").expect(204);
        return browser.post(
                "/api/v1/auth/register",
                Map.of(
                        "email",
                        email,
                        "displayName",
                        displayName,
                        "password",
                        password,
                        "organizationName",
                        "Synthetic organization " + UUID.randomUUID()));
    }

    private static String hashOf(String email) {
        return TestApplication.jdbc()
                .sql("SELECT password_hash FROM identity.users WHERE email = :email")
                .param("email", email)
                .query(String.class)
                .single();
    }

    private static void refused(Api.Reply reply, String problem) {
        assertThat(reply.status()).as(reply.text()).isEqualTo(400);
        assertThat(reply.problem()).isEqualTo(problem);
    }

    @Test
    void aPassphraseOfLowercaseWordsIsEnoughWithoutAnyRuleOfComposition() {
        register(TestOrg.Person.newEmail(), "Synthetic person", "lantern orchard pebble violet")
                .expect(201);
    }

    @Test
    void aPasswordFromTheListOfTheCommonestIsRefused() {
        refused(register(TestOrg.Person.newEmail(), "Synthetic person", "1qaz2wsx3edc4rfv"), "password-too-common");
        refused(register(TestOrg.Person.newEmail(), "Synthetic person", "qwerty123456789"), "password-too-common");
    }

    @Test
    void aPasswordMadeOfThePersonsOwnAddressOrNameIsRefused() {
        String email = TestOrg.Person.newEmail();
        refused(register(email, "Synthetic person", email), "password-too-common");
        refused(
                register(TestOrg.Person.newEmail(), "Synthetic person of letters", "Synthetic person of letters"),
                "password-too-common");
    }

    @Test
    void theSettingsTellThePanelTheLimitsAndThatNoSampleAccountWaitsHere() {
        Api.Reply settings = Api.anonymous().get("/api/v1/auth/settings").expect(200);
        assertThat(settings.json().at("/passwordMinLength").asInt()).isEqualTo(15);
        assertThat(settings.json().at("/passwordMaxLength").asInt()).isEqualTo(128);
        assertThat(settings.json().at("/sampleAccounts").asBoolean())
                .as("sample accounts are offered on the local stack only")
                .isFalse();
    }

    @Test
    void aNewPasswordIsHashedWithArgon2id() {
        String email = TestOrg.Person.newEmail();
        register(email, "Synthetic person", TestOrg.PASSWORD).expect(201);
        assertThat(hashOf(email)).startsWith("{argon2id}$argon2id$v=19$m=19456,t=2,p=1$");
    }

    @Test
    void aBcryptHashIsReplacedByAnArgon2idOneAtTheNextSignIn() {
        String email = TestOrg.Person.newEmail();
        register(email, "Synthetic person", TestOrg.PASSWORD).expect(201);
        String bcrypt = "{bcrypt}" + new BCryptPasswordEncoder(4).encode(TestOrg.PASSWORD);
        TestApplication.jdbc()
                .sql("UPDATE identity.users SET password_hash = :hash WHERE email = :email")
                .param("hash", bcrypt)
                .param("email", email)
                .update();
        Api browser = Api.anonymous();
        browser.get("/api/v1/auth/csrf").expect(204);
        browser.post("/api/v1/auth/login", Map.of("email", email, "password", TestOrg.PASSWORD))
                .expect(200);
        assertThat(hashOf(email)).startsWith("{argon2id}");
        Api again = Api.anonymous();
        again.get("/api/v1/auth/csrf").expect(204);
        again.post("/api/v1/auth/login", Map.of("email", email, "password", TestOrg.PASSWORD))
                .expect(200);
    }

    @Test
    void aSampleAccountStopsTheStartOutsideTheLocalStack() {
        new SampleAccountsGuard(TestApplication.jdbc(), "production").afterSingletonsInstantiated();
        String sample = SampleAccountsGuard.SAMPLE_ACCOUNTS.getLast();
        TestApplication.jdbc()
                .sql("""
                        INSERT INTO identity.users (email, display_name, password_hash)
                        VALUES (:email, 'Synthetic sample viewer', :hash)""")
                .param("email", sample)
                .param("hash", "{bcrypt}" + new BCryptPasswordEncoder(4).encode("password"))
                .update();
        try {
            assertThatThrownBy(() ->
                            new SampleAccountsGuard(TestApplication.jdbc(), "production").afterSingletonsInstantiated())
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("sample");
            assertThatThrownBy(() -> new SampleAccountsGuard(TestApplication.jdbc(), "").afterSingletonsInstantiated())
                    .as("an environment that names none is not the local stack")
                    .isInstanceOf(IllegalStateException.class);
            new SampleAccountsGuard(TestApplication.jdbc(), "local").afterSingletonsInstantiated();
        } finally {
            TestApplication.jdbc()
                    .sql("DELETE FROM identity.users WHERE email = :email")
                    .param("email", sample)
                    .update();
        }
    }
}
