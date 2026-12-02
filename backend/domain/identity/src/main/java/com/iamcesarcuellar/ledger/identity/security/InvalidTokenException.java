package com.iamcesarcuellar.ledger.identity.security;

import org.springframework.security.core.AuthenticationException;

/**
 * A request that carries an API token that is not valid (unknown, revoked, expired or malformed): it is answered 401
 * token-invalid, the same for every reason, and the request goes no further. The session cookie never stands in for it.
 */
public class InvalidTokenException extends AuthenticationException {

    private static final long serialVersionUID = 1L;

    public InvalidTokenException() {
        super("The API token is not valid.");
    }
}
