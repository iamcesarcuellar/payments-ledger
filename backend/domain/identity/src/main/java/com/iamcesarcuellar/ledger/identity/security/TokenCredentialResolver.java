package com.iamcesarcuellar.ledger.identity.security;

import com.iamcesarcuellar.ledger.identity.Caller;
import com.iamcesarcuellar.ledger.identity.internal.ApiTokenService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Optional;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Resolves the API token of the Authorization header, Bearer scheme (ADR 101), before the session: a request that carries
 * one is authenticated by it alone, and one that is not valid ends the request with 401 token-invalid, whatever cookie
 * comes with it. The header is never logged.
 */
@Component
@Order(1)
public class TokenCredentialResolver implements CredentialResolver {

    private final ApiTokenService tokens;

    public TokenCredentialResolver(ApiTokenService tokens) {
        this.tokens = tokens;
    }

    @Override
    public Optional<Caller> resolve(HttpServletRequest request, HttpServletResponse response) {
        String secret = BearerRequests.credential(request);
        if (secret == null) {
            return Optional.empty();
        }
        return Optional.of(tokens.authenticate(secret).orElseThrow(InvalidTokenException::new));
    }
}
