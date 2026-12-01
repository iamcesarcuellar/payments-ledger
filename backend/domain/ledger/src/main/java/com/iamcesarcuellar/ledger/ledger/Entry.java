package com.iamcesarcuellar.ledger.ledger;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A recorded journal entry. It never changes: a mistake is undone by a reversal, another entry that
 * {@code reverses} it. {@code reversedBy} names that reversal once it exists.
 */
public record Entry(
        UUID id,
        UUID organizationId,
        EntryKind kind,
        String description,
        Instant recordedAt,
        UUID recordedBy,
        Origin origin,
        UUID reverses,
        UUID reversedBy,
        List<Line> lines) {}
