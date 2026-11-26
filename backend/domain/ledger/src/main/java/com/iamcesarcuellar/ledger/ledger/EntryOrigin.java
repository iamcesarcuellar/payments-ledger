package com.iamcesarcuellar.ledger.ledger;

import java.util.UUID;

/**
 * The operation an entry comes from, such as a payment or a payout: its type in lowercase words joined
 * by underscores, and its identifier in the module that owns it. Manual entries and reversals have none.
 */
public record EntryOrigin(String type, UUID id) {
}
