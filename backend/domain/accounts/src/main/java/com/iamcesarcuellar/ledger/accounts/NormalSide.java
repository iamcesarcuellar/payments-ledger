package com.iamcesarcuellar.ledger.accounts;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/** The side on which an account's balance grows: debit for assets and expenses, credit for the rest. */
public enum NormalSide {
    DEBIT,
    CREDIT;

    @JsonValue
    public String code() {
        return Codes.of(this);
    }

    @JsonCreator
    public static NormalSide fromCode(String code) {
        return Codes.parse(NormalSide.class, code);
    }
}
