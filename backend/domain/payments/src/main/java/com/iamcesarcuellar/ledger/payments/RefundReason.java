package com.iamcesarcuellar.ledger.payments;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * Why the organization refunds part or all of a payment it received: codes of this product, a commercial decision of
 * whoever received the payment. They travel to the rail as the return's proprietary reason.
 */
public enum RefundReason {
    REQUESTED_BY_PAYER,
    GOODS_RETURNED,
    ORDER_CANCELLED,
    OVERPAYMENT,
    OTHER;

    @JsonValue
    public String code() {
        return Codes.of(this);
    }

    @JsonCreator
    public static RefundReason fromCode(String code) {
        return Codes.parse(RefundReason.class, code);
    }
}
