package com.iamcesarcuellar.ledger.payouts.internal;

import com.iamcesarcuellar.ledger.payouts.BankReason;
import com.iamcesarcuellar.ledger.payouts.CreditedTo;
import com.iamcesarcuellar.ledger.payouts.PayoutStatus;
import java.time.Instant;
import java.util.UUID;

/**
 * A payout as the ledger keeps it: what was asked, the batch that took it, what the bank answered and the entry of
 * each step. {@code reason} is the bank's, on a rejection or a return; {@code creditedTo} says where the money went
 * back on a cancellation, a rejection or a return.
 */
public record Payout(
        UUID id,
        UUID organizationId,
        UUID walletId,
        UUID accountId,
        UUID destinationId,
        long amount,
        String currency,
        PayoutStatus status,
        BankReason reason,
        CreditedTo creditedTo,
        String requestKey,
        UUID requestedBy,
        Instant requestedAt,
        UUID batchId,
        Integer batchPosition,
        Instant batchedAt,
        Instant sentAt,
        Instant paidAt,
        Instant rejectedAt,
        Instant returnedAt,
        Instant cancelledAt,
        UUID cancelledBy,
        String answerMessageId,
        String returnMessageId,
        UUID requestEntryId,
        UUID cancellationEntryId,
        UUID settlementEntryId,
        UUID rejectionEntryId,
        UUID returnEntryId) {}
