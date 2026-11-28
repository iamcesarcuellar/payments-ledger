package com.iamcesarcuellar.ledger.identity;

import java.time.Instant;
import java.util.UUID;

/**
 * How the dashboard learns, without reading identity's tables, how many of the organization's API tokens expire soon
 * (ADR 117): not revoked, not expired yet, and expiring before {@code until}. Counts and an instant, never a secret.
 */
public interface TokenExpiries {

    /** How many tokens expire before {@code until}, and the soonest of their expiries (null when none). */
    record Expiring(long tokens, Instant soonest) {
    }

    Expiring expiring(UUID organizationId, Instant now, Instant until);
}
