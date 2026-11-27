package com.iamcesarcuellar.ledger.payouts.internal;

import com.iamcesarcuellar.ledger.payouts.PayoutStatus;
import java.time.Instant;
import java.util.UUID;

/** Filters of the payout list; an empty one matches everything. {@code from} is inclusive and {@code to} exclusive. */
public record PayoutFilter(PayoutStatus status, UUID walletId, UUID batchId, Instant from, Instant to) {
}
