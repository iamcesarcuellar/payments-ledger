package com.iamcesarcuellar.ledger.tests.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestDatabase;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Sign-ins and registrations are limited (ADR 155, 156): failures are counted per account and per address, past a few
 * of them each attempt waits twice as long as the one before, up to a longest wait, and no account is ever locked for
 * good; an address nobody registered is answered exactly as one somebody did; registrations are counted per address. The
 * count lives in the database, where every instance of the API reads it.
 */
@Tag("security")
class SignInLimitsTest {

    /** A browser before signing in, with its CSRF cookie, from an address of its own. */
    private static Api browser() {
        Api browser = Api.anonymous();
        browser.get("/api/v1/auth/csrf").expect(204);
        return browser;
    }

    /** A browser before signing in, from that address. */
    private static Api browserFrom(String origin) {
        Api browser = Api.anonymous().from(origin);
        browser.get("/api/v1/auth/csrf").expect(204);
        return browser;
    }

    private static Api.Reply signIn(Api browser, String email, String password) {
        return browser.post("/api/v1/auth/login", Map.of("email", email, "password", password));
    }

    private static Api.Reply register(Api browser, String email) {
        return browser.post(
                "/api/v1/auth/register",
                Map.of(
                        "email",
                        email,
                        "displayName",
                        "Synthetic person",
                        "password",
                        TestOrg.PASSWORD,
                        "organizationName",
                        "Synthetic organization " + UUID.randomUUID()));
    }

    private static TestOrg.Person person() {
        return TestOrg.Person.register(TestOrg.Person.newEmail(), "Synthetic organization " + UUID.randomUUID());
    }

    /** The wait a 429 names, in seconds, checked against the problem's own member. */
    private static long waitOf(Api.Reply reply) {
        assertThat(reply.status()).as(reply.text()).isEqualTo(429);
        assertThat(reply.problem()).isEqualTo("too-many-requests");
        long seconds = Long.parseLong(reply.headers().firstValue("Retry-After").orElseThrow());
        assertThat(reply.json().at("/retryAfter").asLong()).isEqualTo(seconds);
        return seconds;
    }

    @Test
    void failuresOfAnAccountImposeAWaitThatEndsAndASuccessForgetsThem() {
        TestOrg.Person person = person();
        Api browser = browser();
        for (int failure = 1; failure <= 6; failure++) {
            assertThat(signIn(browser, person.email(), "not-the-password").status())
                    .as("failure " + failure + " is answered as a failure")
                    .isEqualTo(401);
        }
        long wait = waitOf(signIn(browser, person.email(), TestOrg.PASSWORD));
        assertThat(wait).as("the first wait").isBetween(1L, 30L);
        assertThat(signIn(browser(), person.email(), TestOrg.PASSWORD).status())
                .as("the account waits whatever address it is tried from")
                .isEqualTo(429);
        TestApplication.CLOCK.advance(Duration.ofSeconds(wait + 1));
        signIn(browser, person.email(), TestOrg.PASSWORD).expect(200);
        Api other = browser();
        for (int failure = 1; failure <= 5; failure++) {
            assertThat(signIn(other, person.email(), "not-the-password").status())
                    .as("after a success, failure " + failure + " costs nothing again")
                    .isEqualTo(401);
        }
        signIn(other, person.email(), TestOrg.PASSWORD).expect(200);
    }

    @Test
    void eachFailurePastTheFreeOnesDoublesTheWaitUpToTheLongestAndTheAccountOpensAgain() {
        TestOrg.Person person = person();
        Api browser = browser();
        for (int failure = 1; failure <= 5; failure++) {
            signIn(browser, person.email(), "not-the-password").expect(401);
        }
        List<Long> waits = new ArrayList<>();
        for (int failure = 6; failure <= 12; failure++) {
            signIn(browser, person.email(), "not-the-password").expect(401);
            long wait = waitOf(signIn(browser, person.email(), "not-the-password"));
            waits.add(wait);
            TestApplication.CLOCK.advance(Duration.ofSeconds(wait + 1));
        }
        assertThat(waits).containsExactly(30L, 60L, 120L, 240L, 480L, 900L, 900L);
        signIn(browser, person.email(), TestOrg.PASSWORD).expect(200);
    }

    @Test
    void anAddressNobodyRegisteredIsAnsweredAsOneSomebodyDid() {
        TestOrg.Person person = person();
        String unregistered = TestOrg.Person.newEmail();
        List<String> registeredAnswers = new ArrayList<>();
        List<String> unregisteredAnswers = new ArrayList<>();
        Api one = browser();
        Api other = browser();
        for (int attempt = 1; attempt <= 7; attempt++) {
            Api.Reply registered = signIn(one, person.email(), "not-the-password");
            Api.Reply nobody = signIn(other, unregistered, "not-the-password");
            registeredAnswers.add(registered.status() + " " + registered.problem() + " "
                    + registered.json().path("detail").asString(""));
            unregisteredAnswers.add(nobody.status() + " " + nobody.problem() + " "
                    + nobody.json().path("detail").asString(""));
        }
        assertThat(unregisteredAnswers).isEqualTo(registeredAnswers);
        assertThat(registeredAnswers.getLast()).startsWith("429 too-many-requests");
    }

    @Test
    void failuresFromOneAddressCountAcrossAccounts() {
        String origin = Api.nextOrigin();
        for (int failure = 1; failure <= 21; failure++) {
            signIn(browserFrom(origin), TestOrg.Person.newEmail(), "not-the-password")
                    .expect(401);
        }
        TestOrg.Person person = person();
        waitOf(signIn(browserFrom(origin), person.email(), TestOrg.PASSWORD));
        signIn(browser(), person.email(), TestOrg.PASSWORD).expect(200);
    }

    @Test
    void theCountLivesInTheDatabaseUnderDigestsOnly() throws SQLException {
        String email = TestOrg.Person.newEmail();
        Api browser = browser();
        signIn(browser, email, "not-the-password").expect(401);
        try (Connection connection = TestDatabase.connect();
                PreparedStatement query = connection.prepareStatement("""
                        SELECT kind, attempts FROM identity.attempts
                        WHERE (kind = 'sign-in-account' AND key_hash = sha256(convert_to('account:' || ?, 'UTF8')))
                           OR (kind = 'sign-in-origin' AND key_hash = sha256(convert_to('origin:' || ?, 'UTF8')))
                        ORDER BY kind""")) {
            query.setString(1, email);
            query.setString(2, browser.origin());
            List<String> rows = new ArrayList<>();
            try (ResultSet result = query.executeQuery()) {
                while (result.next()) {
                    rows.add(result.getString("kind") + " " + result.getInt("attempts"));
                }
            }
            assertThat(rows).containsExactly("sign-in-account 1", "sign-in-origin 1");
        }
    }

    @Test
    void registrationsFromOneAddressWaitPastTen() {
        String origin = Api.nextOrigin();
        for (int registration = 1; registration <= 11; registration++) {
            register(browserFrom(origin), TestOrg.Person.newEmail()).expect(201);
        }
        long wait = waitOf(register(browserFrom(origin), TestOrg.Person.newEmail()));
        assertThat(wait).isBetween(1L, 60L);
        assertThat(TestApplication.jdbc()
                        .sql("""
                                SELECT wait_seconds FROM identity.security_events
                                WHERE kind = 'registration_wait_imposed' AND address = CAST(:address AS inet)
                                  AND organization_id IS NULL AND user_id IS NULL""")
                        .param("address", origin)
                        .query(Integer.class)
                        .list())
                .as("the wait the registrations imposed on the address, in the security trail, which is no one's")
                .isNotEmpty()
                .allSatisfy(seconds -> assertThat(seconds).isPositive());
        register(browser(), TestOrg.Person.newEmail()).expect(201);
        TestApplication.CLOCK.advance(Duration.ofSeconds(wait + 1));
        register(browserFrom(origin), TestOrg.Person.newEmail()).expect(201);
    }
}
