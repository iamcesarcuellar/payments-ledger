package com.iamcesarcuellar.ledger.identity.security;

import com.iamcesarcuellar.ledger.identity.AuthenticatedUser;
import com.iamcesarcuellar.ledger.identity.internal.SessionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Resolves the panel session cookie. A cookie that no longer works is removed from the browser. */
@Component
public class SessionCredentialResolver implements CredentialResolver {

    private final SessionCookie cookie;
    private final SessionService sessions;

    public SessionCredentialResolver(SessionCookie cookie, SessionService sessions) {
        this.cookie = cookie;
        this.sessions = sessions;
    }

    @Override
    public Optional<AuthenticatedUser> resolve(HttpServletRequest request, HttpServletResponse response) {
        Optional<String> token = cookie.read(request);
        if (token.isEmpty()) {
            return Optional.empty();
        }
        Optional<AuthenticatedUser> user = sessions.resolve(token.get());
        if (user.isEmpty()) {
            cookie.clear(response);
        }
        return user;
    }
}
