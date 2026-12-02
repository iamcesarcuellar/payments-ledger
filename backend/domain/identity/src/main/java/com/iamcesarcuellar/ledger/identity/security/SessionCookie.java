package com.iamcesarcuellar.ledger.identity.security;

import com.iamcesarcuellar.ledger.identity.IdentityProperties;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/**
 * The panel session cookie: HttpOnly so scripts never see it, SameSite=Strict so other sites never
 * send it. Over HTTPS it is Secure and carries the {@code __Host-} prefix, which binds it to this host and the path
 * {@code /}: no sibling site may set or replace it (ADR 158). On the plain-HTTP local stack it keeps its plain name and
 * is scoped to the API path. The panel and the API share one origin, so it always travels.
 */
@Component
public class SessionCookie {

    /** The prefix browsers only accept on a Secure cookie of path / without a Domain attribute. */
    public static final String HOST_PREFIX = "__Host-";

    private final String name;
    private final String path;
    private final boolean secure;
    private final Clock clock;

    public SessionCookie(IdentityProperties properties, Clock clock) {
        this.secure = properties.session().cookie().secure();
        this.name = secure
                ? HOST_PREFIX + properties.session().cookie().name()
                : properties.session().cookie().name();
        this.path = secure ? "/" : "/api";
        this.clock = clock;
    }

    /** The name the cookie travels under. */
    public String name() {
        return name;
    }

    public Optional<String> read(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return Optional.empty();
        }
        for (Cookie cookie : cookies) {
            if (name.equals(cookie.getName())) {
                return Optional.of(cookie.getValue());
            }
        }
        return Optional.empty();
    }

    public void write(HttpServletResponse response, String token, Instant expiresAt) {
        Duration maxAge = Duration.between(clock.instant(), expiresAt);
        response.addHeader(
                HttpHeaders.SET_COOKIE, builder(token).maxAge(maxAge).build().toString());
    }

    public void clear(HttpServletResponse response) {
        response.addHeader(
                HttpHeaders.SET_COOKIE,
                builder("").maxAge(Duration.ZERO).build().toString());
    }

    private ResponseCookie.ResponseCookieBuilder builder(String value) {
        return ResponseCookie.from(name, value)
                .httpOnly(true)
                .secure(secure)
                .sameSite("Strict")
                .path(path);
    }
}
