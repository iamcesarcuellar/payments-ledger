package com.iamcesarcuellar.ledger.pricing.internal;

import java.time.Instant;
import java.util.UUID;

/** A version of what the organization says of itself as withholding agent; the NIT carries its check digit. */
public record WithholdingAgent(
        UUID id,
        UUID organizationId,
        String legalName,
        String nit,
        String address,
        String city,
        UUID createdBy,
        Instant effectiveFrom) {}
