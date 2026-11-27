package com.iamcesarcuellar.ledger.payments;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * Where an incoming payment stands. It is born received and is accepted or rejected at once; an accepted
 * payment ends completed (the rail settled it and the wallet was credited), unapplied (the rail settled it but
 * the wallet no longer took it: the money waits in 2600 to go back) or failed (the rail did not settle it); a
 * completed or unapplied payment may end returned. Nothing moves back.
 */
public enum PaymentStatus {
    RECEIVED,
    ACCEPTED,
    REJECTED,
    COMPLETED,
    UNAPPLIED,
    FAILED,
    RETURNED;

    @JsonValue
    public String code() {
        return Codes.of(this);
    }

    @JsonCreator
    public static PaymentStatus fromCode(String code) {
        return Codes.parse(PaymentStatus.class, code);
    }

    /** Whether the rail settled the payment and an entry recorded it. */
    public boolean isSettled() {
        return this == COMPLETED || this == UNAPPLIED || this == RETURNED;
    }
}
