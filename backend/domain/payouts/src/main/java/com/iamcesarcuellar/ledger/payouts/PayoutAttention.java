package com.iamcesarcuellar.ledger.payouts;

import java.time.Instant;
import java.util.UUID;

/**
 * The payouts in transit for longer than one bank close (ADR 117), for the dashboard. The ledger does not see the
 * simulated bank close its day; it counts the product's own cutoffs, the batches' business days: a payout requested before
 * the cutoff before the last one was cut by then, and the bank's close of that day should have answered it by the last
 * cutoff. Read from the payouts' own schema.
 */
public interface PayoutAttention {

    /** How many payouts are late in transit, since when the oldest was requested, and the cutoff they were due by. */
    record Late(long payouts, Instant oldestRequestedAt, Instant requestedBefore) {
    }

    Late late(UUID organizationId, Instant now);
}
