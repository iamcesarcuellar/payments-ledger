package com.iamcesarcuellar.ledger.accounts;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/** Who manages an account: the system catalogue, the organization itself, or a wallet. */
public enum AccountOrigin {
    SYSTEM,
    CUSTOM,
    WALLET;

    @JsonValue
    public String code() {
        return Codes.of(this);
    }

    @JsonCreator
    public static AccountOrigin fromCode(String code) {
        return Codes.parse(AccountOrigin.class, code);
    }
}
