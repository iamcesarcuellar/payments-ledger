package com.iamcesarcuellar.ledger.ledger.events;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The body of {@code seal.created} (ADR 108): a seal of an organization's ledger, with its number, what it covers and its
 * fingerprints in hexadecimal SHA-256, so that the last fingerprint of every chain is also kept outside the database, in
 * a topic that never expires. It carries identifiers, counts and amounts in minor units, nothing else.
 */
public record SealCreated(
        long number,
        Long previousNumber,
        int formatVersion,
        Instant sealedAt,
        UUID sealedBy,
        String sealedByKind,
        int entryCount,
        int lineCount,
        UUID firstEntryId,
        UUID lastEntryId,
        List<Total> totals,
        String entriesSha256,
        String previousSha256,
        String sha256) {

    public record Total(String currency, long debits, long credits) {}
}
