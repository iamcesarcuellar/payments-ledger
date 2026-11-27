package com.iamcesarcuellar.ledger.payouts;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/** Where a batch stands: closed with its file built, sent once the bank acknowledged the file, answered once every payout has an answer. */
public enum BatchStatus {
    CLOSED,
    SENT,
    ANSWERED;

    @JsonValue
    public String code() {
        return Codes.of(this);
    }

    @JsonCreator
    public static BatchStatus fromCode(String code) {
        return Codes.parse(BatchStatus.class, code);
    }
}
