package com.iamcesarcuellar.ledger.payments.internal;

import com.iamcesarcuellar.ledger.payments.RefundReason;
import com.iamcesarcuellar.ledger.payments.RefundStatus;
import com.iamcesarcuellar.ledger.payments.StatusReason;
import java.time.Instant;
import java.util.UUID;

/**
 * The refund of part or all of a completed incoming payment, through the rail. Its money waits in the hold
 * {@code holdId} on the wallet, which comes from the refund, until the rail answers; {@code entryId} is the capture of
 * that hold into 1100 once the rail settled it.
 */
public record PaymentRefund(
        UUID id,
        UUID organizationId,
        UUID paymentId,
        long amount,
        String currency,
        RefundReason reason,
        RefundStatus status,
        StatusReason rejectionReason,
        String railMessageId,
        String requestKey,
        UUID requestedBy,
        Instant requestedAt,
        Instant resolvedAt,
        UUID holdId,
        UUID entryId) {}
