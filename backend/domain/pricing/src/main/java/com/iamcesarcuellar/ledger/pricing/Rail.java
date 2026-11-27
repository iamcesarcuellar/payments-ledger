package com.iamcesarcuellar.ledger.pricing;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/** The rails a fee is set for. Today only the instant-payment rail brings money in. */
public enum Rail {
    INSTANT;

    @JsonValue
    public String code() {
        return Codes.of(this);
    }

    @JsonCreator
    public static Rail fromCode(String code) {
        return Codes.parse(Rail.class, code);
    }
}
