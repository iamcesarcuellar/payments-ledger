package com.iamcesarcuellar.ledger.pricing.internal;

import java.time.Instant;
import java.util.UUID;

/** A version of a withholding rule: its name, its rate on the payment's amount and whether it is on. */
public record WithholdingVersion(
        UUID id,
        UUID organizationId,
        UUID ruleId,
        String name,
        int rate,
        boolean enabled,
        UUID createdBy,
        Instant effectiveFrom) {}
