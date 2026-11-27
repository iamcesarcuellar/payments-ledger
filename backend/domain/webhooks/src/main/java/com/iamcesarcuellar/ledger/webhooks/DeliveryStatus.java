package com.iamcesarcuellar.ledger.webhooks;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Locale;

/**
 * Where a delivery stands: pending until a destination answers 2xx (delivered), or until its attempts run out, its
 * destination is disabled or a resend by hand fails (failed). A resend makes any delivery pending again, for one attempt.
 */
public enum DeliveryStatus {
    PENDING,
    DELIVERED,
    FAILED;

    @JsonValue
    public String code() {
        return name().toLowerCase(Locale.ROOT);
    }

    @JsonCreator
    public static DeliveryStatus fromCode(String code) {
        for (DeliveryStatus status : values()) {
            if (status.code().equals(code)) {
                return status;
            }
        }
        throw new IllegalArgumentException("Unknown delivery status: " + code);
    }
}
