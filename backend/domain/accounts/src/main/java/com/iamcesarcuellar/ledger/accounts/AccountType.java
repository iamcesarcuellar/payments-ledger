package com.iamcesarcuellar.ledger.accounts;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/** The five classes of the chart. A child always has its parent's type. */
public enum AccountType {
    ASSET,
    LIABILITY,
    EQUITY,
    INCOME,
    EXPENSE;

    @JsonValue
    public String code() {
        return Codes.of(this);
    }

    @JsonCreator
    public static AccountType fromCode(String code) {
        return Codes.parse(AccountType.class, code);
    }
}
