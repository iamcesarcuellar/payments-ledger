package com.iamcesarcuellar.ledger.accounts;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/** Groups gather other accounts; only posting accounts receive entries, each in one currency. */
public enum AccountKind {
    GROUP,
    POSTING;

    @JsonValue
    public String code() {
        return Codes.of(this);
    }

    @JsonCreator
    public static AccountKind fromCode(String code) {
        return Codes.parse(AccountKind.class, code);
    }
}
