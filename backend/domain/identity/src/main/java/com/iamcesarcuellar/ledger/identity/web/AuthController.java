package com.iamcesarcuellar.ledger.identity.web;

import com.iamcesarcuellar.ledger.common.environment.ExampleSecretsGuard;
import com.iamcesarcuellar.ledger.common.problem.ApiProblems;
import com.iamcesarcuellar.ledger.identity.AuthenticatedUser;
import com.iamcesarcuellar.ledger.identity.IdentityProblems;
import com.iamcesarcuellar.ledger.identity.internal.Attempts;
import com.iamcesarcuellar.ledger.identity.internal.IdentityUserDetails;
import com.iamcesarcuellar.ledger.identity.internal.InvitationService;
import com.iamcesarcuellar.ledger.identity.internal.IssuedSession;
import com.iamcesarcuellar.ledger.identity.internal.MeService;
import com.iamcesarcuellar.ledger.identity.internal.PasswordPolicy;
import com.iamcesarcuellar.ledger.identity.internal.RegistrationService;
import com.iamcesarcuellar.ledger.identity.internal.SessionService;
import com.iamcesarcuellar.ledger.identity.security.CurrentUser;
import com.iamcesarcuellar.ledger.identity.security.SampleAccountsGuard;
import com.iamcesarcuellar.ledger.identity.security.SessionCookie;
import com.iamcesarcuellar.ledger.identity.web.IdentityRequests.LoginRequest;
import com.iamcesarcuellar.ledger.identity.web.IdentityRequests.RegisterRequest;
import com.iamcesarcuellar.ledger.identity.web.IdentityResponses.AuthSettingsResponse;
import com.iamcesarcuellar.ledger.identity.web.IdentityResponses.MeResponse;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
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

    private final AuthenticationManager authenticationManager;
    private final RegistrationService registration;
    private final SessionService sessions;
    private final MeService me;
    private final InvitationService invitations;
    private final Attempts attempts;
    private final PasswordPolicy passwords;
    private final SessionCookie sessionCookie;
    private final CsrfTokenRepository csrfTokens;
    private final Counter signInSucceeded;
    private final Counter signInFailed;
    private final Counter signInLimited;
    private final Counter registered;
    private final Counter registrationLimited;
    private final String environment;

    public AuthController(
            AuthenticationManager authenticationManager,
            RegistrationService registration,
            SessionService sessions,
            MeService me,
            InvitationService invitations,
            Attempts attempts,
            PasswordPolicy passwords,
            SessionCookie sessionCookie,
            CsrfTokenRepository csrfTokens,
            MeterRegistry meters,
            @Value("${" + ExampleSecretsGuard.ENVIRONMENT + ":}") String environment) {
        this.environment = environment;
        this.authenticationManager = authenticationManager;
        this.registration = registration;
        this.sessions = sessions;
        this.me = me;
        this.invitations = invitations;
        this.attempts = attempts;
        this.passwords = passwords;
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
        this.signInLimited = Counter.builder("ledger.identity.sign.ins")
                .tag("outcome", "limited")
                .description("Panel sign-in attempts")
                .register(meters);
        this.registered = Counter.builder("ledger.identity.registrations")
                .tag("outcome", "registered")
                .description("Registration attempts through the panel")
                .register(meters);
        this.registrationLimited = Counter.builder("ledger.identity.registrations")
                .tag("outcome", "limited")
                .description("Registration attempts through the panel")
                .register(meters);
    }

    /**
     * Makes sure the XSRF-TOKEN cookie is set. The panel sends its value back in X-XSRF-TOKEN. The token is the request's
     * own, which Spring Security gives the method: no parameter of the request (ADR 286).
     */
    @Operation(
            summary = "Sets the CSRF cookie",
            description = "Sets the CSRF cookie when the request carries none, and leaves one it carries "
                    + "as it is. Answers 204 with no body.")
    @ApiProblems({})
    @ApiResponse(responseCode = "204", description = "No content")
    @GetMapping("/csrf")
    public ResponseEntity<Void> csrf(@Parameter(hidden = true) CsrfToken token) {
        token.getToken();
        return ResponseEntity.noContent().build();
    }

    /**
     * What the panel shows before anyone signs in: how long a new password must be, and whether this is a local stack,
     * where the demo's sample accounts, with their published password, may exist (ADR 157, 160).
     */
    @Operation(
            summary = "Gives the password's limits and whether sample accounts may exist",
            description = "Answers what the panel shows before anyone signs in: the shortest and the "
                    + "longest a new password may be, and whether the API runs as a local stack, "
                    + "where the demo's sample accounts may exist. Registration and a change of "
                    + "password apply these limits.")
    @ApiProblems({})
    @GetMapping("/settings")
    public AuthSettingsResponse settings() {
        return new AuthSettingsResponse(
                passwords.minLength(), passwords.maxLength(), SampleAccountsGuard.localStack(environment));
    }

    /**
     * Registers a person with their first organization, and signs them in. Registrations are counted per origin, since
     * the answer tells whether an address is taken (ADR 156); the password must meet the policy (ADR 157). Open
     * invitations of the address become memberships.
     */
    @Operation(
            summary = "Registers a person with their first organization and signs them in",
            description = "Creates the person's account and a new organization that they own, with its "
                    + "starter chart of accounts; open invitations of their e-mail address become "
                    + "memberships too. Then it signs the person in: it opens a session, sets its "
                    + "cookie and a new CSRF cookie, and ends any session the request carried. Nothing "
                    + "is sent to the e-mail address to confirm it. Answers 201 with the person and "
                    + "every organization they belong to.")
    @ApiProblems({"email-already-registered", "password-too-long", "password-too-short", "password-too-common"})
    @ApiResponse(responseCode = "201", description = "Created", useReturnTypeSchema = true)
    @PostMapping("/register")
    public ResponseEntity<MeResponse> register(
            @Valid @RequestBody RegisterRequest body, HttpServletRequest request, HttpServletResponse response) {
        String origin = request.getRemoteAddr();
        Optional<Duration> wait = attempts.registrationWait(origin);
        if (wait.isPresent()) {
            registrationLimited.increment();
            throw IdentityProblems.tooManyRegistrations(wait.get());
        }
        attempts.registrationAttempted(origin);
        passwords.check(body.password(), body.email(), body.displayName());
        UUID userId = registration.register(body.email(), body.displayName(), body.password(), body.organizationName());
        invitations.acceptAll(userId);
        registered.increment();
        signIn(userId, request, response);
        return ResponseEntity.status(HttpStatus.CREATED).body(MeResponse.of(me.describe(userId)));
    }

    /**
     * Signs a person in. Failures are counted per account and per origin, and past a few of them each attempt waits
     * longer (ADR 155): during a wait the answer is 429 with Retry-After, even for the right password, and it is the
     * same whether or not the address is registered. A success forgets the account's failures.
     */
    @Operation(
            summary = "Signs a person in with their e-mail address and password",
            description = "Checks the e-mail address and the password, then opens a session: the answer "
                    + "sets its cookie and a new CSRF cookie, and any session the request carried "
                    + "ends. The session ends 12 hours after sign-in, or after 2 hours without use, "
                    + "with the server's defaults. Open invitations of the e-mail address become "
                    + "memberships, and the security trail keeps the sign-in. The answer holds the "
                    + "person and every organization they belong to.")
    @ApiProblems({"invalid-credentials"})
    @PostMapping("/login")
    public MeResponse login(
            @Valid @RequestBody LoginRequest body, HttpServletRequest request, HttpServletResponse response) {
        String origin = request.getRemoteAddr();
        Optional<Duration> wait = attempts.signInWait(body.email(), origin);
        if (wait.isPresent()) {
            signInLimited.increment();
            throw IdentityProblems.tooManySignIns(wait.get());
        }
        UUID userId;
        try {
            Authentication result = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(body.email(), body.password()));
            userId = ((IdentityUserDetails) result.getPrincipal()).userId();
        } catch (AuthenticationException | IllegalArgumentException rejected) {
            signInFailed.increment();
            var _ = attempts.signInFailed(body.email(), origin);
            throw IdentityProblems.invalidCredentials();
        }
        attempts.signInSucceeded(body.email());
        invitations.acceptAll(userId);
        signInSucceeded.increment();
        signIn(userId, request, response);
        return MeResponse.of(me.describe(userId));
    }

    /** Ends the session, if any, and clears both cookies; the trail keeps the sign-out (ADR 181). Always succeeds. */
    @Operation(
            summary = "Signs the person out and clears the session's cookies",
            description = "Ends the session the request carries, if any, and clears the session cookie "
                    + "and the CSRF cookie. The security trail keeps the sign-out. Answers 204, also "
                    + "when the request carries no session.")
    @ApiProblems({})
    @ApiResponse(responseCode = "204", description = "No content")
    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        CurrentUser.find().ifPresent(user -> sessions.signOut(user.credentialId(), user.userId()));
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
