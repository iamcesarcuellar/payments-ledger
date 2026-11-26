package com.iamcesarcuellar.ledger.identity.security;

import com.iamcesarcuellar.ledger.identity.AuthenticatedUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Optional;

/**
 * One way a request can prove who sends it. The panel session cookie is the first; scoped API tokens
 * plug in as another implementation and pass through the same {@link CredentialAuthenticationFilter}.
 */
public interface CredentialResolver {

    /** The caller, or nothing when the request carries no valid credential of this kind. */
    Optional<AuthenticatedUser> resolve(HttpServletRequest request, HttpServletResponse response);
}
