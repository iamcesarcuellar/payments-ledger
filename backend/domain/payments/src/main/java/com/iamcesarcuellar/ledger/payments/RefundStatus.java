package com.iamcesarcuellar.ledger.payments;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/** A refund waits for the rail (pending) until the rail settles it (completed) or rejects it (rejected), once. */
public enum RefundStatus {
    PENDING,
    COMPLETED,
    REJECTED;

    @JsonValue
    public String code() {
        return Codes.of(this);
    }

    @JsonCreator
    public static RefundStatus fromCode(String code) {
        return Codes.parse(RefundStatus.class, code);
    }
}
