package com.iamcesarcuellar.ledger.identity.web;

import com.iamcesarcuellar.ledger.identity.AuthenticatedUser;
import com.iamcesarcuellar.ledger.identity.IdentityProblems;
import com.iamcesarcuellar.ledger.identity.PersonOnly;
import com.iamcesarcuellar.ledger.identity.internal.Attempts;
import com.iamcesarcuellar.ledger.identity.internal.InvitationService;
import com.iamcesarcuellar.ledger.identity.internal.MeService;
import com.iamcesarcuellar.ledger.identity.internal.PasswordPolicy;
import com.iamcesarcuellar.ledger.identity.internal.PasswordService;
import com.iamcesarcuellar.ledger.identity.security.CurrentUser;
import com.iamcesarcuellar.ledger.identity.security.SampleAccountsGuard;
import com.iamcesarcuellar.ledger.identity.web.IdentityRequests.ChangePasswordRequest;
import com.iamcesarcuellar.ledger.identity.web.IdentityResponses.MeResponse;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MeController {

    private final MeService me;
    private final InvitationService invitations;
    private final Attempts attempts;
    private final PasswordPolicy policy;
    private final PasswordService passwords;
    private final Counter passwordChanged;
    private final Counter passwordChangeFailed;
    private final Counter passwordChangeLimited;

    public MeController(
            MeService me,
            InvitationService invitations,
            Attempts attempts,
            PasswordPolicy policy,
            PasswordService passwords,
            MeterRegistry meters) {
        this.me = me;
        this.invitations = invitations;
        this.attempts = attempts;
        this.policy = policy;
        this.passwords = passwords;
        this.passwordChanged = passwordChanges(meters, "changed");
        this.passwordChangeFailed = passwordChanges(meters, "failed");
        this.passwordChangeLimited = passwordChanges(meters, "limited");
    }

    /**
     * The signed-in person and every organization they belong to, with their role in each. Not for API tokens. Their
     * open invitations become memberships first (ADR 156).
     */
    @GetMapping("/api/v1/me")
    @PersonOnly
    public MeResponse me() {
        UUID userId = CurrentUser.require().userId();
        invitations.acceptAll(userId);
        return MeResponse.of(me.describe(userId));
    }

    /**
     * Changes the signed-in person's own password (ADR 205). The current one comes first: a wrong one is counted as a
     * failed sign-in of the account and of the address, and past a few each one waits longer (ADR 155); during a wait
     * the answer is 429, even with the right password. The new one must meet the policy (ADR 157). Every other session
     * of the person ends, and this one goes on. The trail keeps the change, or the failure (ADR 181). Not for API tokens.
     */
    @PutMapping("/api/v1/me/password")
    @PersonOnly
    public ResponseEntity<Void> changePassword(
            @Valid @RequestBody ChangePasswordRequest body, HttpServletRequest request) {
        AuthenticatedUser user = CurrentUser.require();
        if (SampleAccountsGuard.SAMPLE_ACCOUNTS.contains(user.email())) {
            throw IdentityProblems.sampleAccount();
        }
        String origin = request.getRemoteAddr();
        Optional<Duration> wait = attempts.signInWait(user.email(), origin);
        if (wait.isPresent()) {
            passwordChangeLimited.increment();
            throw IdentityProblems.tooManySignIns(wait.get());
        }
        if (!passwords.isCurrent(user.userId(), body.currentPassword())) {
            passwordChangeFailed.increment();
            var _ = attempts.passwordChangeFailed(user.userId(), user.email(), origin);
            throw IdentityProblems.currentPasswordIncorrect();
        }
        attempts.signInSucceeded(user.email());
        policy.check(body.newPassword(), user.email(), user.displayName());
        var _ = passwords.change(user.userId(), user.credentialId(), body.newPassword());
        passwordChanged.increment();
        return ResponseEntity.noContent().build();
    }

    private static Counter passwordChanges(MeterRegistry meters, String outcome) {
        return Counter.builder("ledger.identity.password.changes")
                .tag("outcome", outcome)
                .description("Changes of a person's own password, by outcome")
                .register(meters);
    }
}
