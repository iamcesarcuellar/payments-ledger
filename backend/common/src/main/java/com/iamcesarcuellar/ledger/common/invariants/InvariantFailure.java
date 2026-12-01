package com.iamcesarcuellar.ledger.common.invariants;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A period during which a rule failed in an organization (ADR 115): since when, the numbers the first and the last failing
 * evaluation found, how many evaluations saw it fail, and when it recovered (null while it still fails). It is never
 * deleted, and nothing repairs what it found.
 */
public record InvariantFailure(
        UUID id,
        Invariant invariant,
        Instant failingSince,
        Instant lastSeenAt,
        Instant recoveredAt,
        Map<String, Long> firstFigures,
        Map<String, Long> lastFigures,
        List<String> examples,
        int evaluations) {

    public boolean open() {
        return recoveredAt == null;
    }
}
