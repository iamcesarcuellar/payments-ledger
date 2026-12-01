package com.iamcesarcuellar.ledger.simulator.rail;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A return the rail decided: settled (positions reversed) or rejected with its reason. */
public record RailReturn(
        UUID id,
        UUID transferId,
        String participantId,
        String messageId,
        String returnId,
        String originalTransactionId,
        byte[] fingerprint,
        long amount,
        String currency,
        String reason,
        String status,
        String rejectionReason,
        List<String> faults,
        Instant receivedAt) {}
