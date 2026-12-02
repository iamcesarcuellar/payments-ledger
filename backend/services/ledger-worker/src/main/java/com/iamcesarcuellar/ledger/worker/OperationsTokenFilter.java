package com.iamcesarcuellar.ledger.worker;

import com.iamcesarcuellar.ledger.common.problem.ProblemTypes;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * The worker's operations (rebuild, reprocess, fingerprint, drills, seals and invariants, ADR 83, 106, 115) ask for its
 * operations token in the {@code Authorization} header, as {@code Bearer <token>} (ADR 178): the worker publishes no
 * port, but any container on its network could otherwise call them. Its health, which Docker asks, asks for nothing.
 * The token is compared in constant time, and a request without it, or with another, is answered 401
 * {@code authentication-required} before it reaches any operation; the answer never says which of the two it was.
 */
public final class OperationsTokenFilter extends OncePerRequestFilter {

    /** The shortest token the worker accepts: one that cannot be guessed is longer than this. */
    static final int MIN_LENGTH = 16;

    private static final String PREFIX = "Bearer ";
    private static final String CHALLENGE = "Bearer realm=\"payments-ledger-worker\"";
    private static final byte[] PROBLEM = ("{\"type\":\"" + ProblemTypes.BASE + "authentication-required\","
                    + "\"title\":\"Authentication required\",\"status\":401,"
                    + "\"detail\":\"The worker's operations ask for its operations token in the Authorization header.\"}")
            .getBytes(StandardCharsets.UTF_8);

    private final byte[] token;

    public OperationsTokenFilter(String token) {
        if (token == null || token.strip().length() < MIN_LENGTH) {
            throw new IllegalStateException("The worker's operations token (ledger.worker.operations-token) must have"
                    + " at least " + MIN_LENGTH + " characters");
        }
        this.token = token.strip().getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return "/actuator/health".equals(path) || path.startsWith("/actuator/health/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        if (carriesToken(request.getHeader("Authorization"))) {
            chain.doFilter(request, response);
            return;
        }
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setHeader("WWW-Authenticate", CHALLENGE);
        response.setContentType("application/problem+json");
        response.setContentLength(PROBLEM.length);
        response.getOutputStream().write(PROBLEM);
    }

    private boolean carriesToken(String authorization) {
        if (authorization == null || !authorization.regionMatches(true, 0, PREFIX, 0, PREFIX.length())) {
            return false;
        }
        byte[] offered = authorization.substring(PREFIX.length()).strip().getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(token, offered);
    }
}
