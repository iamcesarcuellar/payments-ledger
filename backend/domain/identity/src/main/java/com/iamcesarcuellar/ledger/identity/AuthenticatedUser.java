package com.iamcesarcuellar.ledger.identity;

import java.io.Serializable;
import java.util.UUID;

/**
 * A person signed in to the panel, once their session has been verified.
 *
 * @param credentialId the session that authenticated the request
 */
public record AuthenticatedUser(UUID userId, String email, String displayName, UUID credentialId)
        implements Caller, Serializable {

    @Override
    public UUID actorId() {
        return userId;
    }
}
