package com.iamcesarcuellar.ledger.identity.internal;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * An API token as the API shows it: never its secret. {@code prefix} is the secret's first characters, enough to tell
 * tokens apart in a list. Its status follows from the instants: revoked, expired, or active.
 */
public record ApiTokenView(
        UUID id,
        UUID organizationId,
        String name,
        String prefix,
        List<String> scopes,
        UUID createdBy,
        Instant createdAt,
        Instant expiresAt,
        Instant lastUsedAt,
        Instant revokedAt,
        UUID revokedBy) {

    public String status(Instant now) {
        if (revokedAt != null) {
            return "revoked";
        }
        if (expiresAt != null && !now.isBefore(expiresAt)) {
            return "expired";
        }
        return "active";
    }
}
