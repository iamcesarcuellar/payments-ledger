package com.iamcesarcuellar.ledger.identity;

import java.io.Serializable;
import java.util.UUID;

/**
 * The caller of a request, once a credential has been verified.
 *
 * @param credentialId the session (or, later, the API token) that authenticated the request
 */
public record AuthenticatedUser(UUID userId, String email, String displayName, UUID credentialId)
        implements Serializable {
}
