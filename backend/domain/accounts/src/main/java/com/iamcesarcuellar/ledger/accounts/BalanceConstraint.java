package com.iamcesarcuellar.ledger.accounts;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/** What the ledger enforces on an account's balance on its normal side. */
public enum BalanceConstraint {
    NONE,
    NON_NEGATIVE;

    @JsonValue
    public String code() {
        return Codes.of(this);
    }

    @JsonCreator
    public static BalanceConstraint fromCode(String code) {
        return Codes.parse(BalanceConstraint.class, code);
    }
}
