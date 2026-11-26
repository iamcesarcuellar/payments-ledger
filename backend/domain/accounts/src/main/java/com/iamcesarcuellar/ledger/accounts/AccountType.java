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

    /** Debit for assets and expenses, credit for the rest; the database derives the same column. */
    public NormalSide normalSide() {
        return this == ASSET || this == EXPENSE ? NormalSide.DEBIT : NormalSide.CREDIT;
    }

    @JsonCreator
    public static AccountType fromCode(String code) {
        return Codes.parse(AccountType.class, code);
    }
}
