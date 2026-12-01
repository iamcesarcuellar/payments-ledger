package com.iamcesarcuellar.ledger.pricing.internal;

import java.time.Instant;
import java.util.UUID;

/**
 * A version of a release delay: the organization's default for merchants when {@code walletId} is empty (always
 * enabled), a merchant's exception otherwise; an exception that is not enabled sends the merchant back to the default.
 */
public record ReleaseDelay(
        UUID id,
        UUID organizationId,
        UUID walletId,
        boolean enabled,
        Integer delaySeconds,
        UUID createdBy,
        Instant effectiveFrom) {}
