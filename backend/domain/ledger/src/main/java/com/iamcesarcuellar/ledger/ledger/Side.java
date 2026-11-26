package com.iamcesarcuellar.ledger.ledger;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/** The side of a line. In each currency of an entry, the debit lines add up to the credit lines. */
public enum Side {
    DEBIT,
    CREDIT;

    @JsonValue
    public String code() {
        return Codes.of(this);
    }

    @JsonCreator
    public static Side fromCode(String code) {
        return Codes.parse(Side.class, code);
    }

    public Side opposite() {
        return this == DEBIT ? CREDIT : DEBIT;
    }
}
