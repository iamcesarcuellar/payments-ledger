package com.iamcesarcuellar.ledger.payouts;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * Where the money of a cancelled, rejected or returned payout went back to: its wallet, or account 2700 (payouts to
 * return to holders) when the wallet no longer took entries because it was closed.
 */
public enum CreditedTo {
    WALLET,
    PAYOUTS_TO_RETURN;

    @JsonValue
    public String code() {
        return Codes.of(this);
    }

    @JsonCreator
    public static CreditedTo fromCode(String code) {
        return Codes.parse(CreditedTo.class, code);
    }
}
