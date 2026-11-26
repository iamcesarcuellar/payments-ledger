package com.iamcesarcuellar.ledger.common.idempotency;

import java.util.Objects;
import java.util.UUID;

/**
 * Whose keys a key is compared with: those sent inside the active organization, or, where a request
 * has no active organization (creating one), those of the user.
 */
public record IdempotencyScope(String kind, UUID id) {

    public IdempotencyScope {
        Objects.requireNonNull(kind);
        Objects.requireNonNull(id);
    }

    public static IdempotencyScope organization(UUID organizationId) {
        return new IdempotencyScope("organization", organizationId);
    }

    public static IdempotencyScope user(UUID userId) {
        return new IdempotencyScope("user", userId);
    }
}
