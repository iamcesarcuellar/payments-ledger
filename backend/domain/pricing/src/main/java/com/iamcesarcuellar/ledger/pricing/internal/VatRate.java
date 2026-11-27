package com.iamcesarcuellar.ledger.pricing.internal;

import java.time.Instant;
import java.util.UUID;

/** A version of the organization's VAT rate on the fee, in thousandths of a percent; it may be zero. */
public record VatRate(UUID id, UUID organizationId, int rate, UUID createdBy, Instant effectiveFrom) {
}
