package com.iamcesarcuellar.ledger.accounts;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/** Accounts are never deleted: they are closed, and may be reopened. */
public enum AccountStatus {
    ACTIVE,
    CLOSED;

    @JsonValue
    public String code() {
        return Codes.of(this);
    }

    @JsonCreator
    public static AccountStatus fromCode(String code) {
        return Codes.parse(AccountStatus.class, code);
    }
}
