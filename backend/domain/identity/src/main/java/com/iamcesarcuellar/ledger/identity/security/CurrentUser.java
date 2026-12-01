package com.iamcesarcuellar.ledger.identity.security;

import com.iamcesarcuellar.ledger.identity.AuthenticatedToken;
import com.iamcesarcuellar.ledger.identity.AuthenticatedUser;
import com.iamcesarcuellar.ledger.identity.Caller;
import com.iamcesarcuellar.ledger.identity.IdentityProblems;
import java.util.Optional;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** Access to the authenticated caller of the current request: a person, or an API token. */
public final class CurrentUser {

    private CurrentUser() {}

    /** Whoever sends the request, person or token. */
    public static Optional<Caller> caller() {
        Authentication authentication =
                SecurityContextHolder.getContextHolderStrategy().getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof Caller caller) {
            return Optional.of(caller);
        }
        return Optional.empty();
    }

    public static Caller requireCaller() {
        return caller().orElseThrow(() -> new AuthenticationCredentialsNotFoundException("Sign in to continue."));
    }

    /** The person signed in, if the request comes from one. */
    public static Optional<AuthenticatedUser> find() {
        return caller().filter(AuthenticatedUser.class::isInstance).map(AuthenticatedUser.class::cast);
    }

    /** The person signed in: an API token is answered 403 person-required (ADR 102), no credential 401. */
    public static AuthenticatedUser require() {
        Caller caller = requireCaller();
        if (caller instanceof AuthenticatedToken) {
            throw IdentityProblems.personRequired();
        }
        return (AuthenticatedUser) caller;
    }
}
