package com.iamcesarcuellar.ledger.pricing.internal;

import com.iamcesarcuellar.ledger.pricing.Rail;
import java.time.Instant;
import java.util.UUID;

/**
 * A version of a fee tariff: the organization's default for a rail when {@code walletId} is empty, a merchant's
 * exception otherwise. A version that is not enabled ends the tariff (its four amounts and the rate are empty).
 */
public record FeeTariff(
        UUID id,
        UUID organizationId,
        Rail rail,
        UUID walletId,
        boolean enabled,
        Integer rate,
        Long fixedAmount,
        Long minimumAmount,
        Long maximumAmount,
        UUID createdBy,
        Instant effectiveFrom) {}
