package com.iamcesarcuellar.ledger.pricing.internal;

import com.iamcesarcuellar.ledger.pricing.WithholdingTax;
import java.time.Instant;
import java.util.UUID;

/** A withholding rule: the tax it withholds on account of, fixed when it is created. Its versions say the rest. */
public record WithholdingRule(UUID id, UUID organizationId, WithholdingTax tax, UUID createdBy, Instant createdAt) {
}
