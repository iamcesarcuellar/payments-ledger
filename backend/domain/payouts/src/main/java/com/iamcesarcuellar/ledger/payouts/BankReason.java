package com.iamcesarcuellar.ledger.payouts;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * Why the bank rejected or returned a payout: external codes of ISO 20022, with the meaning ISO gives them. Any other
 * code the bank sends is kept as MS03.
 */
public enum BankReason {
    /** Incorrect account number. */
    AC01,
    /** Closed account. */
    AC04,
    /** Blocked account. */
    AC06,
    /** Insufficient funds. */
    AM04,
    /** Incorrect bank identifier. */
    RC01,
    /** Reason not specified. */
    MS03;

    @JsonValue
    public String code() {
        return name();
    }

    @JsonCreator
    public static BankReason fromCode(String code) {
        return valueOf(code);
    }

    /** The reason a code names, or MS03 for a code outside this list. */
    public static BankReason fromCodeOrOther(String code) {
        for (BankReason reason : values()) {
            if (reason.name().equals(code)) {
                return reason;
            }
        }
        return MS03;
    }
}
