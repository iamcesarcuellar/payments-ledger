package com.iamcesarcuellar.ledger.simulator.rail;

import java.time.Instant;

/** A participant of the rail: a ledger organization (with its delivery address) or the simulated external one. */
public record Participant(
        String id, String kind, String name, String reference, String deliveryUrl, Instant createdAt) {

    public boolean isExternal() {
        return "external".equals(kind);
    }
}
