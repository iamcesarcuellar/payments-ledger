package com.iamcesarcuellar.ledger.identity.security;

import com.iamcesarcuellar.ledger.identity.Caller;
import java.util.List;
import org.springframework.security.authentication.AbstractAuthenticationToken;

/** An authenticated request. The principal is the {@link Caller}: a person or an API token; no secret is kept here. */
public final class CredentialAuthenticationToken extends AbstractAuthenticationToken {

    private final Caller caller;

    public CredentialAuthenticationToken(Caller caller) {
        super(List.of());
        this.caller = caller;
        setAuthenticated(true);
    }

    @Override
    public Object getCredentials() {
        return "";
    }

    @Override
    public Caller getPrincipal() {
        return caller;
    }

    @Override
    public String getName() {
        return caller.actorId().toString();
    }
}
