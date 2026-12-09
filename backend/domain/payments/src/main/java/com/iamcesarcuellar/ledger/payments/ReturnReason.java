package com.iamcesarcuellar.ledger.payments;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * Why a payment is returned to its payer. It travels in the return message as a proprietary reason of the
 * simulated rail.
 */
public enum ReturnReason {
    /** The wallet's holder asked for the money to go back. */
    REQUESTED_BY_HOLDER,
    /** The holder does not recognize the payment. */
    NOT_RECOGNIZED,
    /** The payer paid the same thing twice. */
    DUPLICATE_PAYMENT,
    /** The payment looks fraudulent. */
    SUSPECTED_FRAUD,
    /** The wallet was closed when the money arrived (an unapplied payment). */
    WALLET_CLOSED,
    OTHER;

    @JsonValue
    public String code() {
        return Codes.of(this);
    }

    @JsonCreator
    public static ReturnReason fromCode(String code) {
        return Codes.parse(ReturnReason.class, code);
    }
}
