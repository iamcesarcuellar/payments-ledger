package com.iamcesarcuellar.ledger.ledger;

import java.util.List;
import java.util.UUID;

/**
 * The capture of a hold: {@code amount} of it (all of it when empty) leaves the held account in one entry
 * and reaches the destinations, whose amounts add up to it; the rest of the hold is released at the same
 * instant. Without a description, the entry takes the hold's. {@code capturedBy} is who captures it.
 */
public record HoldCapture(
        UUID organizationId,
        UUID holdId,
        Long amount,
        List<HoldDestination> destinations,
        String description,
        UUID capturedBy) {

    public HoldCapture {
        destinations = destinations == null ? List.of() : List.copyOf(destinations);
    }
}
