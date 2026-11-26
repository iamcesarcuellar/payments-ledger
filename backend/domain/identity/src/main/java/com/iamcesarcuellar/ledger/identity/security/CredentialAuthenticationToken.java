package com.iamcesarcuellar.ledger.identity.security;

import com.iamcesarcuellar.ledger.identity.AuthenticatedUser;
import java.util.List;
import org.springframework.security.authentication.AbstractAuthenticationToken;

/** An authenticated request. The principal is the {@link AuthenticatedUser}; no secret is kept here. */
public final class CredentialAuthenticationToken extends AbstractAuthenticationToken {

    private final AuthenticatedUser user;

    public CredentialAuthenticationToken(AuthenticatedUser user) {
        super(List.of());
        this.user = user;
        setAuthenticated(true);
    }

    @Override
    public Object getCredentials() {
        return "";
    }

    @Override
    public AuthenticatedUser getPrincipal() {
        return user;
    }

    @Override
    public String getName() {
        return user.userId().toString();
    }
}
