package com.iamcesarcuellar.ledger.payments.internal;

import com.iamcesarcuellar.ledger.payments.PaymentStatus;
import com.iamcesarcuellar.ledger.payments.ReturnReason;
import com.iamcesarcuellar.ledger.payments.ReturnStatus;
import com.iamcesarcuellar.ledger.payments.StatusReason;
import java.time.Instant;
import java.util.UUID;

/**
 * The return of an incoming payment. {@code fromStatus} says where the money was when it was asked for: in the
 * wallet (completed; then {@code holdId} names the hold that keeps it apart) or in 2600 (unapplied).
 */
public record PaymentReturn(UUID id, UUID organizationId, UUID paymentId, PaymentStatus fromStatus, long amount,
        String currency, ReturnReason reason, ReturnStatus status, StatusReason rejectionReason, String railMessageId,
        String requestKey, UUID requestedBy, Instant requestedAt, Instant resolvedAt, UUID holdId, UUID entryId) {
}
