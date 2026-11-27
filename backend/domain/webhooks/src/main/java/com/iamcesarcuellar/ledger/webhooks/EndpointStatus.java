package com.iamcesarcuellar.ledger.webhooks;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Locale;

/**
 * Where a webhook destination stands. Active, it receives deliveries. Paused by a member, it gets no new deliveries and
 * those waiting stay until it is resumed. Disabled, by a member or by the system after too many failed deliveries in a
 * row, it gets no new deliveries and those waiting end failed (they can be resent by hand once it is resumed).
 */
public enum EndpointStatus {
    ACTIVE,
    PAUSED,
    DISABLED;

    @JsonValue
    public String code() {
        return name().toLowerCase(Locale.ROOT);
    }

    @JsonCreator
    public static EndpointStatus fromCode(String code) {
        for (EndpointStatus status : values()) {
            if (status.code().equals(code)) {
                return status;
            }
        }
        throw new IllegalArgumentException("Unknown webhook status: " + code);
    }
}
