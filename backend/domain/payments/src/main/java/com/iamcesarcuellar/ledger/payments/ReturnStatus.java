package com.iamcesarcuellar.ledger.payments;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/** Where the return of a payment stands: pending until the rail answers, then completed or rejected. */
public enum ReturnStatus {
    PENDING,
    COMPLETED,
    REJECTED;

    @JsonValue
    public String code() {
        return Codes.of(this);
    }

    @JsonCreator
    public static ReturnStatus fromCode(String code) {
        return Codes.parse(ReturnStatus.class, code);
    }
}
