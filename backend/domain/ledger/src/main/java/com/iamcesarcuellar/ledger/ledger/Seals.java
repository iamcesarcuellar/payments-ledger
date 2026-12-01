package com.iamcesarcuellar.ledger.ledger;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The sealed ledger (ADR 106 to 109), for the worker's job and its management endpoint. A seal takes the entries of an
 * organization that no seal holds yet and that its transaction sees, in seals of at most the configured size, and chains
 * each to the one before. Verifying recomputes every digest and fingerprint from the entries as they are now.
 */
public interface Seals {

    /** Seals what waits, in as many seals as needed; none when nothing waits. {@code sealedBy} is who asked. */
    List<Seal> sealPending(UUID organizationId, UUID sealedBy);

    /** The organizations with entries that wait for a seal. */
    List<UUID> organizationsWaiting();

    /** What waits for a seal in the organization, and since when. */
    Waiting waiting(UUID organizationId);

    /** Of what waits for a seal in the organization, the entries recorded before {@code before}: the late ones. */
    Waiting waitingSince(UUID organizationId, Instant before);

    /** What waits for a seal in the whole ledger, and since when. */
    Waiting waitingEverywhere();

    /** Recomputes the organization's chain. */
    Verification verify(UUID organizationId);

    /** Recomputes the chain of every organization that has seals or entries. */
    List<Verification> verifyAll();

    /** A seal as it is kept. Fingerprints are hexadecimal SHA-256. */
    record Seal(
            UUID organizationId,
            long number,
            int formatVersion,
            Instant sealedAt,
            UUID sealedBy,
            int entryCount,
            int lineCount,
            UUID firstEntryId,
            UUID lastEntryId,
            List<Total> totals,
            String entriesSha256,
            String previousSha256,
            String sha256) {}

    /** What a seal's entries move in one currency: debits equal credits. */
    record Total(String currency, long debits, long credits) {}

    /** How many entries wait for a seal, how many lines they have, and the instant of the oldest (null when none). */
    record Waiting(long entries, long lines, Instant oldestRecordedAt) {}

    /**
     * The result of recomputing an organization's chain: {@code intact} when every seal matches, otherwise
     * {@code firstMismatch} is the first seal that does not, and {@code mismatches} every finding (at most 100). Warnings
     * do not break the chain: an entry sealed after the seal before its own was made by more than the margin.
     */
    record Verification(
            UUID organizationId,
            Instant verifiedAt,
            boolean intact,
            long seals,
            long entries,
            long lines,
            Long lastNumber,
            String lastSha256,
            Mismatch firstMismatch,
            List<Mismatch> mismatches,
            List<Warning> warnings,
            Waiting waiting) {}

    /**
     * One finding: {@code problem} is seal_altered (the seal's own fields no longer give its fingerprint),
     * chain_broken (it does not name the fingerprint of the seal before it, or a number is missing), entry_changed,
     * entry_missing, entry_extra (an entry the database places in this seal that it does not list), entry_unplaced (an
     * entry it lists that the database no longer places in it), totals_changed or head_mismatch.
     */
    record Mismatch(long sealNumber, String problem, UUID entryId, String detail) {}

    /** {@code problem} is late_entry. */
    record Warning(long sealNumber, String problem, UUID entryId, Instant recordedAt, Instant previousSealedAt) {}
}
