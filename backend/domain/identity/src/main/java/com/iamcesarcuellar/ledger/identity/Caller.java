package com.iamcesarcuellar.ledger.identity;

import java.util.UUID;

/**
 * Who sends a request, once its credential has been verified: a person signed in to the panel ({@link AuthenticatedUser})
 * or an API token of an organization ({@link AuthenticatedToken}).
 */
public sealed interface Caller permits AuthenticatedUser, AuthenticatedToken {

    /** The identifier that records name as their actor: the user's, or the token's (ADR 103). */
    UUID actorId();
}
