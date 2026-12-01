package com.iamcesarcuellar.ledger.identity.web;

import com.iamcesarcuellar.ledger.identity.AuthenticatedUser;
import com.iamcesarcuellar.ledger.identity.IdentityProblems;
import com.iamcesarcuellar.ledger.identity.internal.IdentityUserDetails;
import com.iamcesarcuellar.ledger.identity.internal.IssuedSession;
import com.iamcesarcuellar.ledger.identity.internal.MeService;
import com.iamcesarcuellar.ledger.identity.internal.RegistrationService;
import com.iamcesarcuellar.ledger.identity.internal.SessionService;
import com.iamcesarcuellar.ledger.identity.security.CurrentUser;
import com.iamcesarcuellar.ledger.identity.security.SessionCookie;
import com.iamcesarcuellar.ledger.identity.web.IdentityRequests.LoginRequest;
import com.iamcesarcuellar.ledger.identity.web.IdentityRequests.RegisterRequest;
import com.iamcesarcuellar.ledger.identity.web.IdentityResponses.MeResponse;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Registration, sign-in and sign-out for the panel. Every write here is protected against CSRF. */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private static final int BCRYPT_MAX_BYTES = 72;

    private final AuthenticationManager authenticationManager;
    private final RegistrationService registration;
    private final SessionService sessions;
    private final MeService me;
    private final SessionCookie sessionCookie;
    private final CsrfTokenRepository csrfTokens;
    private final Counter signInSucceeded;
    private final Counter signInFailed;
    private final Counter registered;

    public AuthController(
            AuthenticationManager authenticationManager,
            RegistrationService registration,
            SessionService sessions,
            MeService me,
            SessionCookie sessionCookie,
            CsrfTokenRepository csrfTokens,
            MeterRegistry meters) {
        this.authenticationManager = authenticationManager;
        this.registration = registration;
        this.sessions = sessions;
        this.me = me;
        this.sessionCookie = sessionCookie;
        this.csrfTokens = csrfTokens;
        this.signInSucceeded = Counter.builder("ledger.identity.sign.ins")
                .tag("outcome", "succeeded")
                .description("Panel sign-in attempts")
                .register(meters);
        this.signInFailed = Counter.builder("ledger.identity.sign.ins")
                .tag("outcome", "failed")
                .description("Panel sign-in attempts")
                .register(meters);
        this.registered = Counter.builder("ledger.identity.registrations")
                .description("Users registered through the panel")
                .register(meters);
    }

    /** Makes sure the XSRF-TOKEN cookie is set. The panel sends its value back in X-XSRF-TOKEN. */
    @GetMapping("/csrf")
    public ResponseEntity<Void> csrf(CsrfToken token) {
        token.getToken();
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/register")
    public ResponseEntity<MeResponse> register(
            @Valid @RequestBody RegisterRequest body, HttpServletRequest request, HttpServletResponse response) {
        if (body.password().getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_BYTES) {
            throw IdentityProblems.passwordTooLong();
        }
        UUID userId = registration.register(body.email(), body.displayName(), body.password(), body.organizationName());
        registered.increment();
        signIn(userId, request, response);
        return ResponseEntity.status(HttpStatus.CREATED).body(MeResponse.of(me.describe(userId)));
    }

    @PostMapping("/login")
    public MeResponse login(
            @Valid @RequestBody LoginRequest body, HttpServletRequest request, HttpServletResponse response) {
        UUID userId;
        try {
            Authentication result = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(body.email(), body.password()));
            userId = ((IdentityUserDetails) result.getPrincipal()).userId();
        } catch (AuthenticationException | IllegalArgumentException rejected) {
            signInFailed.increment();
            throw IdentityProblems.invalidCredentials();
        }
        signInSucceeded.increment();
        signIn(userId, request, response);
        return MeResponse.of(me.describe(userId));
    }

    /** Ends the session, if any, and clears both cookies. Always succeeds. */
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        CurrentUser.find().map(AuthenticatedUser::credentialId).ifPresent(sessions::revoke);
        sessionCookie.clear(response);
        csrfTokens.saveToken(null, request, response);
        return ResponseEntity.noContent().build();
    }

    /** Opens a new session (never reusing one) and rotates the CSRF token. */
    private void signIn(UUID userId, HttpServletRequest request, HttpServletResponse response) {
        CurrentUser.find().map(AuthenticatedUser::credentialId).ifPresent(sessions::revoke);
        IssuedSession session = sessions.open(userId);
        sessionCookie.write(response, session.token(), session.expiresAt());
        csrfTokens.saveToken(csrfTokens.generateToken(request), request, response);
    }
}
