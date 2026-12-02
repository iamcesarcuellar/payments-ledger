package com.iamcesarcuellar.ledger.tests.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.identity.IdentityProperties;
import com.iamcesarcuellar.ledger.identity.Role;
import com.iamcesarcuellar.ledger.identity.security.IdentitySecurityConfiguration;
import com.iamcesarcuellar.ledger.identity.security.SessionCookie;
import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import jakarta.servlet.http.Cookie;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfToken;

/**
 * Sessions (ADR 158, 159): signing out ends one on the server, so its cookie is worth nothing afterwards; a role
 * changed or a membership taken away counts from the very next request; the session cookie is HttpOnly and
 * SameSite=Strict, and over TLS both cookies are Secure and carry the {@code __Host-} prefix; and a write is accepted
 * only with the CSRF token in its header, never with the token as a parameter. Their idle and absolute limits are
 * tried by {@code RacesAtTheEdgesTest}.
 */
@Tag("security")
class SessionsTest {

    private static final String SESSION_COOKIE = "ledger_session";

    @Test
    void signingOutEndsTheSessionOnTheServer() {
        TestOrg organization = TestOrg.create();
        Api owner = organization.owner();
        String session = owner.cookie(SESSION_COOKIE);
        assertThat(session).as("the session's cookie").isNotBlank();
        owner.post("/api/v1/auth/logout", null).expect(204);
        Api.Reply replayed = Api.anonymous()
                .request("GET", "/api/v1/me")
                .header("Cookie", SESSION_COOKIE + "=" + session)
                .send();
        assertThat(replayed.status())
                .as("the cookie of a session that signed out, sent again → " + replayed.text())
                .isEqualTo(401);
    }

    @Test
    void aRoleChangedOrAMembershipTakenAwayCountsFromTheNextRequest() {
        TestOrg organization = TestOrg.create();
        TestOrg.Person admin = organization.memberPerson(Role.ADMIN);
        Api session = admin.session().in(organization.id);
        session.post("/api/v1/organization/invitations", Map.of("email", TestOrg.Person.newEmail(), "role", "viewer"))
                .expect(201);
        organization
                .owner()
                .patch("/api/v1/organization/members/" + admin.userId(), Map.of("role", "viewer"))
                .expect(200);
        Api.Reply demoted = session.post(
                "/api/v1/organization/invitations", Map.of("email", TestOrg.Person.newEmail(), "role", "viewer"));
        assertThat(demoted.status())
                .as("the next request, as a viewer → " + demoted.text())
                .isEqualTo(403);
        session.get("/api/v1/organization").expect(200);
        organization
                .owner()
                .delete("/api/v1/organization/members/" + admin.userId())
                .expect(204);
        Api.Reply removed = session.get("/api/v1/organization");
        assertThat(removed.status())
                .as("the next request, removed → " + removed.text())
                .isEqualTo(404);
        assertThat(removed.problem()).isEqualTo("organization-not-found");
    }

    @Test
    void theSessionCookieIsHttpOnlyAndStrictAndTheCsrfCookieIsStrict() {
        Api browser = Api.anonymous();
        browser.get("/api/v1/auth/csrf").expect(204);
        TestOrg.Person person = TestOrg.Person.register(TestOrg.Person.newEmail(), "Synthetic organization of cookies");
        Api.Reply signedIn = browser.post(
                        "/api/v1/auth/login", Map.of("email", person.email(), "password", TestOrg.PASSWORD))
                .expect(200);
        List<String> cookies = signedIn.headers().allValues(HttpHeaders.SET_COOKIE);
        assertThat(cookies)
                .filteredOn(cookie -> cookie.startsWith(SESSION_COOKIE + "="))
                .singleElement()
                .satisfies(cookie -> assertThat(cookie)
                        .contains("HttpOnly")
                        .contains("SameSite=Strict")
                        .contains("Path=/api")
                        .doesNotContain("Domain="));
        assertThat(cookies)
                .filteredOn(cookie -> cookie.startsWith(IdentitySecurityConfiguration.CSRF_COOKIE + "="))
                .singleElement()
                .satisfies(cookie -> assertThat(cookie)
                        .contains("SameSite=Strict")
                        .contains("Path=/")
                        .doesNotContain("HttpOnly")
                        .doesNotContain("Domain="));
    }

    @Test
    void overTlsBothCookiesAreSecureAndCarryTheHostPrefix() {
        IdentityProperties tests = TestApplication.bean(IdentityProperties.class);
        assertThat(tests.session().cookie().secure())
                .as("the tests' plain HTTP, as the local stack's")
                .isFalse();
        IdentityProperties secure = new IdentityProperties(
                new IdentityProperties.Session(
                        tests.session().idleTimeout(),
                        tests.session().absoluteTimeout(),
                        new IdentityProperties.Cookie(tests.session().cookie().name(), true)),
                tests.tokens(),
                tests.passwords(),
                tests.signIn(),
                tests.registration(),
                tests.rateLimits());
        SessionCookie session = new SessionCookie(secure, TestApplication.CLOCK);
        assertThat(session.name()).isEqualTo("__Host-" + SESSION_COOKIE);
        MockHttpServletResponse signedIn = new MockHttpServletResponse();
        session.write(signedIn, "a-token", TestApplication.CLOCK.instant().plus(Duration.ofHours(2)));
        assertThat(signedIn.getHeader(HttpHeaders.SET_COOKIE))
                .startsWith("__Host-" + SESSION_COOKIE + "=a-token")
                .contains("Path=/;")
                .contains("Secure")
                .contains("HttpOnly")
                .contains("SameSite=Strict")
                .doesNotContain("Domain=");

        CookieCsrfTokenRepository csrf = IdentitySecurityConfiguration.csrfCookies(true);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/auth/csrf");
        MockHttpServletResponse answered = new MockHttpServletResponse();
        CsrfToken token = csrf.generateToken(request);
        csrf.saveToken(token, request, answered);
        Cookie cookie = answered.getCookie("__Host-XSRF-TOKEN");
        assertThat(cookie).as("the CSRF cookie, under its prefixed name").isNotNull();
        assertThat(cookie.getValue()).isEqualTo(token.getToken());
        assertThat(cookie.getSecure()).isTrue();
        assertThat(cookie.getPath()).isEqualTo("/");
        assertThat(cookie.getDomain()).isNull();
        assertThat(cookie.isHttpOnly()).as("the panel reads it").isFalse();
        assertThat(cookie.getAttribute("SameSite")).isEqualTo("Strict");
    }

    /** The token counts only in the X-XSRF-TOKEN header: as a parameter of the query or of a form it is ignored. */
    @Test
    void aWriteWithTheCsrfTokenAsAParameterInsteadOfTheHeaderIsRefused() {
        TestOrg organization = TestOrg.create();
        Api owner = organization.owner();
        String token = owner.cookie(IdentitySecurityConfiguration.CSRF_COOKIE);
        assertThat(token).isNotBlank();
        Api.Reply inQuery = owner.request("PATCH", "/api/v1/organization?_csrf=" + token)
                .body(Map.of("name", "Renamed by a parameter"))
                .without("X-XSRF-TOKEN")
                .send();
        assertThat(inQuery.status())
                .as("the token in the query → " + inQuery.text())
                .isEqualTo(403);
        Api.Reply inForm = owner.request("POST", "/api/v1/auth/logout")
                .body("_csrf=" + token)
                .contentType("application/x-www-form-urlencoded")
                .without("X-XSRF-TOKEN")
                .send();
        assertThat(inForm.status()).as("the token in a form → " + inForm.text()).isEqualTo(403);
        owner.get("/api/v1/me").expect(200);
        assertThat(owner.get("/api/v1/organization").expect(200).string("/name"))
                .isNotEqualTo("Renamed by a parameter");
    }
}
