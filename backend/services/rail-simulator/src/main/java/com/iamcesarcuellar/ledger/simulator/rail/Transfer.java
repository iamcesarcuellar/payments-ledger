package com.iamcesarcuellar.ledger.simulator.rail;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A transfer of the rail: the payer's order, where it went, and how it ended. */
public record Transfer(
        UUID id,
        String debtorParticipant,
        String creditorParticipant,
        String endToEndId,
        String orderMessageId,
        String deliveryMessageId,
        byte[] fingerprint,
        long amount,
        String currency,
        String keyType,
        String keyValue,
        String creditorAccount,
        String creditorName,
        String debtorName,
        String debtorAccount,
        String reference,
        String channel,
        String status,
        String reason,
        List<String> faults,
        String creditorAnswer,
        Instant acceptedAt,
        Instant deadlineAt,
        Instant deliveredAt,
        Instant answeredAt,
        Instant resolvedAt,
        Instant notifiedAt) {

    public boolean isPending() {
        return "pending".equals(status);
    }
}
