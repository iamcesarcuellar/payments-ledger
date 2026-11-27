package com.iamcesarcuellar.ledger.payouts;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/** How a batch was cut: by the worker at the scheduled cutoff, or at once by a member. */
public enum Cutoff {
    SCHEDULED,
    MANUAL;

    @JsonValue
    public String code() {
        return Codes.of(this);
    }

    @JsonCreator
    public static Cutoff fromCode(String code) {
        return Codes.parse(Cutoff.class, code);
    }
}
