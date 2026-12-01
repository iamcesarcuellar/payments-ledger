package com.iamcesarcuellar.ledger.payments.internal;

import com.iamcesarcuellar.ledger.payments.PaymentStatus;
import com.iamcesarcuellar.ledger.payments.StatusReason;
import java.time.Instant;
import java.util.UUID;

/**
 * An incoming payment as the ledger keeps it: what the rail delivered, what the ledger decided, how it ended. A payment
 * credited to a wallet since charges exist says when its net is available ({@code availableAt}) and, when the release
 * schedule set it apart, which hold keeps it ({@code releaseHoldId}).
 */
public record IncomingPayment(
        UUID id,
        UUID organizationId,
        String participantId,
        String railTransactionId,
        String railMessageId,
        String endToEndId,
        byte[] fingerprint,
        Long amount,
        String currency,
        String keyType,
        String keyValue,
        String creditorAccount,
        String debtorName,
        String debtorAccount,
        String debtorParticipant,
        String reference,
        UUID walletId,
        UUID accountId,
        PaymentStatus status,
        StatusReason reason,
        Instant orderedAt,
        Instant receivedAt,
        Instant decidedAt,
        Instant settledAt,
        Instant failedAt,
        Instant returnedAt,
        UUID entryId,
        UUID releaseHoldId,
        Instant availableAt) {}
