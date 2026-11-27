package com.iamcesarcuellar.ledger.accounts;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * The identity document of a holder: a citizenship card (CC), a foreigner's identity card (CE), a tax
 * identification number (NIT, with its check digit) or a passport (PP).
 */
public enum DocumentType {
    CC,
    CE,
    NIT,
    PP;

    @JsonValue
    public String code() {
        return Codes.of(this);
    }

    @JsonCreator
    public static DocumentType fromCode(String code) {
        return Codes.parse(DocumentType.class, code);
    }
}
