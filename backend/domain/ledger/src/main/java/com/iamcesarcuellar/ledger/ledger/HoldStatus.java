package com.iamcesarcuellar.ledger.ledger;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * Where a hold stands. Every hold is born active and leaves that state once, for one of the other three,
 * which are final: captured by an entry, released by someone, or expired by the worker.
 */
public enum HoldStatus {
    ACTIVE,
    CAPTURED,
    RELEASED,
    EXPIRED;

    @JsonValue
    public String code() {
        return Codes.of(this);
    }

    @JsonCreator
    public static HoldStatus fromCode(String code) {
        return Codes.parse(HoldStatus.class, code);
    }
}
