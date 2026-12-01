package com.iamcesarcuellar.ledger.common.invariants;

import java.time.Instant;
import java.util.List;

/**
 * What every check of one evaluation shares: the instant it started, how many examples a result keeps, and the horizon of
 * the outbox, before which published events may have been purged (ADR 70): a fact older than it may have no event left
 * in the outbox, so the rule of events checks it only for duplicates.
 */
public record CheckContext(Instant now, int exampleLimit, Instant eventHorizon) {

    /** At most {@link #exampleLimit()} of these identifiers. */
    public List<String> examples(List<String> identifiers) {
        return identifiers.size() <= exampleLimit
                ? List.copyOf(identifiers)
                : List.copyOf(identifiers.subList(0, exampleLimit));
    }
}
