package com.iamcesarcuellar.ledger.payouts.internal;

import com.iamcesarcuellar.ledger.payouts.BatchStatus;
import com.iamcesarcuellar.ledger.payouts.Cutoff;
import java.time.Instant;
import java.util.UUID;

/**
 * A batch of payouts and its file, built once when it was cut and kept with its SHA-256. The file's bytes are read
 * apart ({@link BatchRepository#file}); here are its figures and how its sending goes.
 */
public record Batch(
        UUID id,
        UUID organizationId,
        int number,
        BatchStatus status,
        Cutoff cutoff,
        UUID closedBy,
        Instant closedAt,
        String participantId,
        String currency,
        int payoutCount,
        long controlSum,
        String messageId,
        String fileName,
        String fileType,
        byte[] fileSha256,
        int fileSize,
        int sendAttempts,
        Instant lastAttemptAt,
        String lastError,
        String bankFileId,
        Instant sentAt,
        Instant statusQueriedAt,
        int statusQueries,
        Instant answeredAt) {}
