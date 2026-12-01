package com.iamcesarcuellar.ledger.payouts.internal;

import java.time.Instant;
import java.util.UUID;

/**
 * A file the bank published for an organization, kept as the worker took it from the bank's outbox. Its status is
 * received until it is applied; a copy of a message already applied is repeated, and a file nobody can read is
 * unreadable. The bytes are read apart.
 */
public record BankFile(
        UUID id,
        UUID organizationId,
        String bankFileId,
        long sequence,
        String fileType,
        String messageId,
        byte[] sha256,
        Instant receivedAt,
        String status,
        Instant appliedAt) {}
