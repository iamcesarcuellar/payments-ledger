package com.iamcesarcuellar.ledger.identity.security;

import com.iamcesarcuellar.ledger.common.problem.ProblemTypes;
import com.iamcesarcuellar.ledger.identity.IdentityProblems;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * RFC 9457 answers for security failures, whether raised by a handler or by the filter chain
 * (through {@link ProblemSecurityHandlers}). Runs before the generic problem advice. Every 401 names the Bearer scheme
 * in WWW-Authenticate, the one an API token travels in.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SecurityProblemHandler {

    private static final String CHALLENGE = "Bearer realm=\"payments-ledger\"";

    @ExceptionHandler(InvalidTokenException.class)
    public ResponseEntity<ProblemDetail> invalidToken(InvalidTokenException ex) {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.WWW_AUTHENTICATE, CHALLENGE)
                .body(IdentityProblems.tokenInvalid().getBody());
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<ProblemDetail> unauthenticated(AuthenticationException ex) {
        ProblemDetail problem = problem(
                HttpStatus.UNAUTHORIZED,
                IdentityProblems.AUTHENTICATION_REQUIRED,
                "Authentication required",
                "Sign in to continue, or send an API token in the Authorization header.");
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.WWW_AUTHENTICATE, CHALLENGE)
                .body(problem);
    }

    @ExceptionHandler(CsrfException.class)
    public ResponseEntity<ProblemDetail> csrf(CsrfException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(problem(
                        HttpStatus.FORBIDDEN,
                        IdentityProblems.CSRF_TOKEN_INVALID,
                        "Invalid CSRF token",
                        "Send the X-XSRF-TOKEN header with the value of the XSRF-TOKEN cookie."));
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ProblemDetail> denied(AccessDeniedException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(problem(
                        HttpStatus.FORBIDDEN,
                        IdentityProblems.ACCESS_DENIED,
                        "Access denied",
                        "You are not allowed to perform this request."));
    }

    private static ProblemDetail problem(HttpStatus status, String slug, String title, String detail) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(ProblemTypes.of(slug));
        problem.setTitle(title);
        return problem;
    }
}
