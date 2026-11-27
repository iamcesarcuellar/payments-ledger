package com.iamcesarcuellar.ledger.identity.security;

import com.iamcesarcuellar.ledger.identity.Caller;
import com.iamcesarcuellar.ledger.identity.internal.SessionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Optional;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Resolves the panel session cookie, after the API token: a request with a Bearer header never reaches here. A cookie
 * that no longer works is removed from the browser.
 */
@Component
@Order(2)
public class SessionCredentialResolver implements CredentialResolver {

    private final SessionCookie cookie;
    private final SessionService sessions;

    public SessionCredentialResolver(SessionCookie cookie, SessionService sessions) {
        this.cookie = cookie;
        this.sessions = sessions;
    }

    @Override
    public Optional<Caller> resolve(HttpServletRequest request, HttpServletResponse response) {
        Optional<String> token = cookie.read(request);
        if (token.isEmpty()) {
            return Optional.empty();
        }
        Optional<Caller> user = sessions.resolve(token.get()).map(Caller.class::cast);
        if (user.isEmpty()) {
            cookie.clear(response);
        }
        return user;
    }
}
