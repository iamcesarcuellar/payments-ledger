package com.iamcesarcuellar.ledger.payments;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * The five kinds of payment key: the holder's identity document number, a Colombian mobile number (10 digits
 * starting with 3), an email address (in lowercase), an alphanumeric identifier that the ledger generates (@
 * followed by letters or digits), and a merchant code that the ledger assigns, for merchants only.
 */
public enum KeyType {
    DOCUMENT,
    MOBILE,
    EMAIL,
    ALPHANUMERIC,
    MERCHANT_CODE;

    @JsonValue
    public String code() {
        return Codes.of(this);
    }

    @JsonCreator
    public static KeyType fromCode(String code) {
        return Codes.parse(KeyType.class, code);
    }

    /** Whether the ledger writes the key's value itself, from the holder or by generating it. */
    public boolean isAssigned() {
        return this == DOCUMENT || this == ALPHANUMERIC || this == MERCHANT_CODE;
    }
}
