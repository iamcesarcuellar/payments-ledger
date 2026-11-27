package com.iamcesarcuellar.ledger.payouts;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/** A destination takes payouts while active; once deactivated it takes none, and it is never edited or deleted. */
public enum DestinationStatus {
    ACTIVE,
    INACTIVE;

    @JsonValue
    public String code() {
        return Codes.of(this);
    }

    @JsonCreator
    public static DestinationStatus fromCode(String code) {
        return Codes.parse(DestinationStatus.class, code);
    }
}
