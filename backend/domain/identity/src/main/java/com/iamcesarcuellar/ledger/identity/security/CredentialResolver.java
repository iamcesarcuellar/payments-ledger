package com.iamcesarcuellar.ledger.identity.security;

import com.iamcesarcuellar.ledger.identity.Caller;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Optional;

/**
 * One way a request can prove who sends it: the API token in the Authorization header (ADR 101), then the panel session
 * cookie, both through the same {@link CredentialAuthenticationFilter}, in that order.
 */
public interface CredentialResolver {

    /**
     * The caller, or nothing when the request carries no credential of this kind. A credential of this kind that is not
     * valid throws {@link InvalidTokenException} when no other kind may stand in for it.
     */
    Optional<Caller> resolve(HttpServletRequest request, HttpServletResponse response);
}
