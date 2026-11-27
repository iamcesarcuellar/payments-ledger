package com.iamcesarcuellar.ledger.identity;

import java.util.Optional;
import java.util.UUID;

/**
 * How other modules learn, without reading identity's tables, which person created an API token: the dual approval of a
 * reconciliation adjustment is by two people, so the creator of the token that proposed one does not approve it either
 * (ADR 102). Served by the API only; the worker decides nothing a person decides.
 */
public interface TokenCreators {

    /** The member who created the token, if the identifier is one of the organization's tokens. */
    Optional<UUID> creatorOf(UUID organizationId, UUID tokenId);
}
