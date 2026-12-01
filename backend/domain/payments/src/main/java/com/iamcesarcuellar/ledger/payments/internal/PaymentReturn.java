package com.iamcesarcuellar.ledger.payments.internal;

import com.iamcesarcuellar.ledger.payments.PaymentStatus;
import com.iamcesarcuellar.ledger.payments.ReturnReason;
import com.iamcesarcuellar.ledger.payments.ReturnStatus;
import com.iamcesarcuellar.ledger.payments.StatusReason;
import java.time.Instant;
import java.util.UUID;

/**
 * The return of an incoming payment. {@code fromStatus} says where the money was when it was asked for: in the
 * wallet (completed) or in 2600 (unapplied). A completed payment's return gives back two parts: the net the wallet
 * kept, set apart by the hold {@code holdId} (none when the net was zero) and captured by the entry {@code entryId},
 * and what the organization charged, {@code chargesAmount}, given back by the entry {@code chargesEntryId}.
 */
public record PaymentReturn(
        UUID id,
        UUID organizationId,
        UUID paymentId,
        PaymentStatus fromStatus,
        long amount,
        String currency,
        ReturnReason reason,
        ReturnStatus status,
        StatusReason rejectionReason,
        String railMessageId,
        String requestKey,
        UUID requestedBy,
        Instant requestedAt,
        Instant resolvedAt,
        UUID holdId,
        UUID entryId,
        long chargesAmount,
        UUID chargesEntryId) {}
