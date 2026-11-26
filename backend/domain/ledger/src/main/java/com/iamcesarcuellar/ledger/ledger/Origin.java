package com.iamcesarcuellar.ledger.ledger;

import java.util.UUID;

/**
 * The operation an entry or a hold comes from, such as a payment or a payout: its type in lowercase words
 * joined by underscores, and its identifier in the module that owns it. Manual entries, reversals and holds
 * placed by hand have none; the entry that captures a hold comes from that hold.
 */
public record Origin(String type, UUID id) {

    /** The type of origin of the entry that captures a hold, whose identifier is the hold's. */
    public static final String HOLD = "hold";

    public static Origin hold(UUID holdId) {
        return new Origin(HOLD, holdId);
    }
}
