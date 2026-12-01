package com.iamcesarcuellar.ledger.common.invariants;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * The last result of one rule in one organization, as kept: what it found, when, and what asked for the evaluation
 * ({@code job}, {@code request} or {@code command}).
 */
public record InvariantResult(
        Invariant invariant,
        InvariantStatus status,
        Map<String, Long> figures,
        List<String> examples,
        String reason,
        String note,
        Instant checkedSince,
        Instant evaluatedAt,
        String trigger) {

    public InvariantResult {
        // In the order of their names: Map.copyOf would iterate in an order that changes from one start to the next.
        figures = figures == null ? Map.of() : java.util.Collections.unmodifiableMap(new java.util.TreeMap<>(figures));
        examples = examples == null ? List.of() : List.copyOf(examples);
    }

    public String requirement() {
        return invariant.requirement();
    }

    static InvariantResult of(Invariant invariant, Outcome outcome, Instant evaluatedAt, String trigger) {
        return new InvariantResult(
                invariant,
                outcome.status(),
                outcome.figures(),
                outcome.examples(),
                outcome.reason(),
                outcome.note(),
                outcome.checkedSince(),
                evaluatedAt,
                trigger);
    }
}
