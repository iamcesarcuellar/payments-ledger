package com.iamcesarcuellar.ledger.common.invariants;

import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Locale;

/**
 * The three outcomes of a rule: it holds; it fails, with its numbers and some identifiers as examples; or it cannot be
 * evaluated now, with the reason (something it depends on is behind by design, such as the projection), which is not a
 * failure.
 */
public enum InvariantStatus {
    HOLDS,
    NOT_EVALUABLE,
    FAILS;

    @JsonValue
    public String code() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static InvariantStatus fromCode(String code) {
        return valueOf(code.toUpperCase(Locale.ROOT));
    }

    /**
     * The worse of two outcomes: a failure over anything, then not evaluable over holding. The outcomes are declared from
     * the best to the worst, which is their natural order.
     */
    InvariantStatus worse(InvariantStatus other) {
        return compareTo(other) >= 0 ? this : other;
    }
}
