package com.iamcesarcuellar.ledger.payments;

import java.util.Optional;
import java.util.UUID;

/**
 * How other modules learn, without reading payments' tables, the reference the rail knows an operation by (ADR 91): of
 * an incoming payment, the rail's transaction identifier; of a return or a refund, the identifier the organization gave
 * it before the rail (the return's own identifier without hyphens, as it is sent); of a hold placed by a return or a
 * refund, that of its return or refund. Anything else (a manual entry, a hold placed by hand) has none. Read-only.
 */
public interface RailReferences {

    /** The rail's reference of the operation an entry or a hold comes from, by its origin's type and identifier. */
    Optional<String> of(UUID organizationId, String originType, UUID originId);
}
