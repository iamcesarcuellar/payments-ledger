package com.iamcesarcuellar.ledger.ledger.internal;

import com.iamcesarcuellar.ledger.ledger.HoldStatus;
import java.util.UUID;

/** Filters of the hold list; an empty one matches everything. {@code accountId} keeps the holds on that account. */
public record HoldFilter(UUID accountId, HoldStatus status) {
}
