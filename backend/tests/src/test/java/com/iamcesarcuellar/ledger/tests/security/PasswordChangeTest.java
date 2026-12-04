package com.iamcesarcuellar.ledger.tests.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * A person changes their own password (ADR 205): only by giving the current one, whose failures are counted as failed
 * sign-ins of the account and the address (ADR 155); the new one meets the policy (ADR 157); every other session of
 * theirs ends and this one goes on; the trail keeps the change and each failure (ADR 181); and an API token changes
 * nobody's. The sample accounts keep the demo's password: the panel's tests try that against the stack, where they
 * exist.
 */
@Tag("security")
class PasswordChangeTest {

    private static final String CHANGE = "/api/v1/me/password";
    private static final String TRAIL = "/api/v1/organization/security-events";
    private static final String NEW_PASSWORD = "a new phrase of several synthetic words";

    @Test
    void theCurrentPasswordChangesItEveryOtherSessionEndsAndThisOneGoesOn() {
        TestOrg.Person person = person();
        Api here = person.session().in(person.organizationId());
        Api elsewhere = signedIn(person.email(), TestOrg.PASSWORD).in(person.organizationId());
        elsewhere.get("/api/v1/me").expect(200);

        here.put(CHANGE, change(TestOrg.PASSWORD, NEW_PASSWORD)).expect(204);

        here.get("/api/v1/me").expect(200);
        Api.Reply ended = elsewhere.get("/api/v1/me");
        assertThat(ended.status()).as("the other session → " + ended.text()).isEqualTo(401);
        assertThat(signIn(person.email(), TestOrg.PASSWORD).status())
                .as("the old password")
                .isEqualTo(401);
        signIn(person.email(), NEW_PASSWORD).expect(200);

        List<JsonNode> changed = theirs(here, person.userId()).stream()
                .filter(event -> "password_changed".equals(event.path("kind").asString(null)))
                .toList();
        assertThat(changed).as("the trail of the change").hasSize(1);
        assertThat(changed.getFirst().get("actorId").asString())
                .as("the person changed it")
                .isEqualTo(person.userId().toString());
        assertThat(changed.getFirst().get("address").asString()).isEqualTo(here.origin());
    }

    @Test
    void aWrongCurrentPasswordChangesNothingAndCountsAsAFailedSignIn() {
        TestOrg.Person person = person();
        Api session = person.session().in(person.organizationId());
        for (int failure = 1; failure <= 6; failure++) {
            Api.Reply wrong = session.put(CHANGE, change("not-the-password", NEW_PASSWORD));
            assertThat(wrong.status())
                    .as("failure " + failure + " → " + wrong.text())
                    .isEqualTo(403);
            assertThat(wrong.problem()).isEqualTo("current-password-incorrect");
        }
        Api.Reply waiting = session.put(CHANGE, change(TestOrg.PASSWORD, NEW_PASSWORD));
        assertThat(waiting.status())
                .as("the right password, while the wait lasts → " + waiting.text())
                .isEqualTo(429);
        long wait = Long.parseLong(waiting.headers().firstValue("Retry-After").orElseThrow());
        assertThat(wait).as("the first wait").isBetween(1L, 30L);
        assertThat(signIn(person.email(), TestOrg.PASSWORD).status())
                .as("a sign-in of the account waits as well")
                .isEqualTo(429);
        session.get("/api/v1/me").expect(200);

        List<JsonNode> events = theirs(session, person.userId());
        assertThat(count(events, "password_change_failed")).isEqualTo(6);
        assertThat(count(events, "sign_in_wait_imposed")).isEqualTo(1);
        assertThat(count(events, "password_changed")).isZero();

        TestApplication.CLOCK.advance(Duration.ofSeconds(wait + 1));
        session.put(CHANGE, change(TestOrg.PASSWORD, NEW_PASSWORD)).expect(204);
        signIn(person.email(), NEW_PASSWORD).expect(200);
    }

    @Test
    void theNewPasswordMeetsThePolicyOrNothingChanges() {
        TestOrg.Person person = person();
        Api session = person.session().in(person.organizationId());
        Api.Reply tooShort = session.put(CHANGE, change(TestOrg.PASSWORD, "short one"));
        assertThat(tooShort.status()).as(tooShort.text()).isEqualTo(400);
        assertThat(tooShort.problem()).isEqualTo("password-too-short");
        Api.Reply ownAddress = session.put(CHANGE, change(TestOrg.PASSWORD, person.email()));
        assertThat(ownAddress.status()).as(ownAddress.text()).isEqualTo(400);
        assertThat(ownAddress.problem()).isEqualTo("password-too-common");
        Api.Reply missing = session.put(CHANGE, Map.of("currentPassword", TestOrg.PASSWORD));
        assertThat(missing.status()).as(missing.text()).isEqualTo(400);
        signIn(person.email(), TestOrg.PASSWORD).expect(200);
        assertThat(count(theirs(session, person.userId()), "password_changed")).isZero();
    }

    @Test
    void anApiTokenChangesNobodysPassword() {
        TestOrg organization = TestOrg.create();
        Api.Reply refused = organization.api().put(CHANGE, change(TestOrg.PASSWORD, NEW_PASSWORD));
        assertThat(refused.status()).as(refused.text()).isEqualTo(403);
        assertThat(refused.problem()).isEqualTo("person-required");
    }

    private static Map<String, Object> change(String current, String next) {
        return Map.of("currentPassword", current, "newPassword", next);
    }

    private static TestOrg.Person person() {
        return TestOrg.Person.register(TestOrg.Person.newEmail(), "Synthetic organization " + UUID.randomUUID());
    }

    private static Api.Reply signIn(String email, String password) {
        Api browser = Api.anonymous();
        browser.get("/api/v1/auth/csrf").expect(204);
        return browser.post("/api/v1/auth/login", Map.of("email", email, "password", password));
    }

    /** A browser signed in as that person: a session of its own, from an address of its own. */
    private static Api signedIn(String email, String password) {
        Api browser = Api.anonymous();
        browser.get("/api/v1/auth/csrf").expect(204);
        browser.post("/api/v1/auth/login", Map.of("email", email, "password", password))
                .expect(200);
        return browser;
    }

    /** The rows of the organization's trail about that person, newest first. */
    private static List<JsonNode> theirs(Api reader, UUID userId) {
        List<JsonNode> events = new ArrayList<>();
        String cursor = null;
        do {
            Api.Reply page = reader.get(TRAIL + "?limit=200" + (cursor == null ? "" : "&cursor=" + cursor))
                    .expect(200);
            page.at("/items").forEach(event -> {
                if (userId.toString().equals(event.path("userId").asString(null))) {
                    events.add(event);
                }
            });
            cursor = page.at("/nextCursor").isNull() ? null : page.string("/nextCursor");
        } while (cursor != null);
        return events;
    }

    private static long count(List<JsonNode> events, String kind) {
        return events.stream()
                .filter(event -> kind.equals(event.path("kind").asString(null)))
                .count();
    }
}
