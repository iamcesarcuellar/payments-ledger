package com.iamcesarcuellar.ledger.ledger.internal;

import com.iamcesarcuellar.ledger.common.ids.ActorKind;
import com.iamcesarcuellar.ledger.ledger.EntryKind;
import java.time.Instant;
import java.util.UUID;

/**
 * Filters of the entry list; an empty one matches everything. {@code accountId} keeps the entries with a line on that
 * account; {@code from} is inclusive and {@code to} exclusive; {@code originType} and {@code originId} keep the entries
 * of an operation; {@code recordedByKind} those a person, an API token or the system recorded, and {@code recordedBy}
 * those of one actor.
 */
public record EntryFilter(
        UUID accountId,
        EntryKind kind,
        Instant from,
        Instant to,
        String originType,
        UUID originId,
        ActorKind recordedByKind,
        UUID recordedBy) {

    public EntryFilter(UUID accountId, EntryKind kind, Instant from, Instant to) {
        this(accountId, kind, from, to, null, null, null, null);
    }
}
