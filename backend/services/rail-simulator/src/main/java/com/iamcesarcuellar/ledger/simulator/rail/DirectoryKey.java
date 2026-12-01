package com.iamcesarcuellar.ledger.simulator.rail;

import java.time.Instant;
import java.util.UUID;

/** A key of the directory: which account of which participant it names, and its holder. */
public record DirectoryKey(
        UUID id,
        String type,
        String value,
        String participantId,
        String accountReference,
        String holderName,
        boolean merchant,
        String status,
        Instant registeredAt,
        Instant cancelledAt) {}
