package com.iamcesarcuellar.ledger.ledger;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * Why an entry exists. Manual entries are recorded by a member; a reversal undoes another entry and is
 * created only by {@link Ledger#reverse}. The modules that move money will add their own kinds.
 */
public enum EntryKind {
    MANUAL,
    REVERSAL;

    @JsonValue
    public String code() {
        return Codes.of(this);
    }

    @JsonCreator
    public static EntryKind fromCode(String code) {
        return Codes.parse(EntryKind.class, code);
    }
}
