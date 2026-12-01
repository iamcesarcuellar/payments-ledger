package com.iamcesarcuellar.ledger.identity.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;

/**
 * Requests that carry an API token: an Authorization header of the Bearer scheme. They are authenticated by the token
 * alone, never by the session cookie, so they need no CSRF token (ADR 101).
 */
public final class BearerRequests {

    private static final String SCHEME = "Bearer ";

    private BearerRequests() {}

    public static boolean matches(HttpServletRequest request) {
        return credential(request) != null;
    }

    /** What follows the Bearer scheme, or null when the request carries no such header. */
    static String credential(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header == null
                || header.length() < SCHEME.length()
                || !header.regionMatches(true, 0, SCHEME, 0, SCHEME.length())) {
            return null;
        }
        return header.substring(SCHEME.length()).strip();
    }
}
