package com.iamcesarcuellar.ledger.payouts;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/** The kind of bank account a payout goes to: a savings or a checking account. */
public enum BankAccountType {
    SAVINGS,
    CHECKING;

    @JsonValue
    public String code() {
        return Codes.of(this);
    }

    @JsonCreator
    public static BankAccountType fromCode(String code) {
        return Codes.parse(BankAccountType.class, code);
    }
}
