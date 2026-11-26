package com.iamcesarcuellar.ledger.ledger.internal;

import com.iamcesarcuellar.ledger.ledger.EntryKind;
import java.time.Instant;
import java.util.UUID;

/**
 * Filters of the entry list; an empty one matches everything. {@code accountId} keeps the entries with a
 * line on that account; {@code from} is inclusive and {@code to} exclusive.
 */
public record EntryFilter(UUID accountId, EntryKind kind, Instant from, Instant to) {
}
