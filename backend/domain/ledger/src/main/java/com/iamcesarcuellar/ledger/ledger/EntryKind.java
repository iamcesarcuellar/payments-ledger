package com.iamcesarcuellar.ledger.ledger;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * Why an entry exists. Manual entries are recorded by a member; a reversal undoes another entry and is
 * created only by {@link Ledger#reverse}; a hold capture moves money that a hold set aside, comes from that
 * hold and is created only by {@link Holds#capture}. An incoming payment credits what the instant-payment rail
 * settled and comes from that payment; a payment return gives back, through the rail, a payment that could not
 * be applied, and comes from that return. Each entry of the last two kinds is the only one from its origin.
 */
public enum EntryKind {
    MANUAL,
    REVERSAL,
    HOLD_CAPTURE,
    INCOMING_PAYMENT,
    PAYMENT_RETURN;

    @JsonValue
    public String code() {
        return Codes.of(this);
    }

    @JsonCreator
    public static EntryKind fromCode(String code) {
        return Codes.parse(EntryKind.class, code);
    }
}
