package com.iamcesarcuellar.ledger.accounts;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/** Who holds a wallet. */
public enum HolderKind {
    CUSTOMER,
    MERCHANT;

    @JsonValue
    public String code() {
        return Codes.of(this);
    }

    @JsonCreator
    public static HolderKind fromCode(String code) {
        return Codes.parse(HolderKind.class, code);
    }
}
