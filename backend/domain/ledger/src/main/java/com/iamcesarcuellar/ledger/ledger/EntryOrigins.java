package com.iamcesarcuellar.ledger.ledger;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * The entries of the operations of other modules, as the ledger keeps them (ADR 115): each module's part of the rule
 * that every operation that moves money has its entry, and every entry of an operation has its operation, compares its
 * own records with these, in its own snapshot. Reads take no lock.
 */
public interface EntryOrigins {

    /** An entry and the operation it says it comes from. */
    record OriginEntry(UUID entryId, String kind, String originType, UUID originId) {
    }

    /** The capture of a hold, with the operation the hold says it comes from. */
    record CaptureEntry(UUID entryId, UUID holdId, String holdOriginType, UUID holdOriginId) {
    }

    /** The organization's entries whose origin is of one of these types. */
    List<OriginEntry> entriesFrom(UUID organizationId, Collection<String> originTypes);

    /** The organization's entries that capture a hold whose origin is of one of these types. */
    List<CaptureEntry> capturesOfHoldsFrom(UUID organizationId, Collection<String> holdOriginTypes);
}
