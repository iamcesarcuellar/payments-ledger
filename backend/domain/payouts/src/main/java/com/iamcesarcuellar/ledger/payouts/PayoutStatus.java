package com.iamcesarcuellar.ledger.payouts;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * Where a payout stands. Its money left the wallet when it was requested; until a cut takes it into a batch it may be
 * cancelled; the batch's file reaches the bank (sent); the bank pays it or rejects it when it closes its day; a paid
 * payout may come back from the bank later (returned). It only moves forward, once per step.
 */
public enum PayoutStatus {
    REQUESTED,
    CANCELLED,
    BATCHED,
    SENT,
    PAID,
    REJECTED,
    RETURNED;

    @JsonValue
    public String code() {
        return Codes.of(this);
    }

    @JsonCreator
    public static PayoutStatus fromCode(String code) {
        return Codes.parse(PayoutStatus.class, code);
    }

    /** Whether the bank has not answered it yet: its money is in payouts in transit (2300). */
    public boolean inTransit() {
        return this == REQUESTED || this == BATCHED || this == SENT;
    }
}
