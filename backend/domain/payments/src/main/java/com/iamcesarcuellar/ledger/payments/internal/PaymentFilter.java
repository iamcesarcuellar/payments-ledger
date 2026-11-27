package com.iamcesarcuellar.ledger.payments.internal;

import com.iamcesarcuellar.ledger.payments.PaymentStatus;
import java.time.Instant;
import java.util.UUID;

/** Filters of the payment list; an empty one matches everything. {@code from} is inclusive and {@code to} exclusive. */
public record PaymentFilter(PaymentStatus status, UUID walletId, Instant from, Instant to) {
}
