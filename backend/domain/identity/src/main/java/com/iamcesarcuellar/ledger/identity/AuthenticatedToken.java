package com.iamcesarcuellar.ledger.identity;

import java.io.Serializable;
import java.util.Set;
import java.util.UUID;

/**
 * An API token of an organization, once its secret has been verified (ADR 101). It acts only within its organization,
 * with at most its scopes and at most what the member who created it may do now ({@code creatorRole}); what it does is
 * recorded in its own name, {@code tokenId} (ADR 103). No secret is kept here.
 */
public record AuthenticatedToken(
        UUID tokenId, UUID organizationId, String name, UUID createdBy, Role creatorRole, Set<Permission> scopes)
        implements Caller, Serializable {

    public AuthenticatedToken {
        scopes = Set.copyOf(scopes);
    }

    @Override
    public UUID actorId() {
        return tokenId;
    }
}
