package com.iamcesarcuellar.ledger.payments;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * Where a payment key stands. A key lives in the ledger and in the rail's directory, or in neither: it is
 * pending while the rail registers it, active once both have it, refused when the rail did not take it;
 * cancelling while the rail forgets it, and cancelled once neither has it. Only an active key receives payments.
 */
public enum KeyStatus {
    PENDING,
    ACTIVE,
    CANCELLING,
    CANCELLED,
    REFUSED;

    @JsonValue
    public String code() {
        return Codes.of(this);
    }

    @JsonCreator
    public static KeyStatus fromCode(String code) {
        return Codes.parse(KeyStatus.class, code);
    }
}
