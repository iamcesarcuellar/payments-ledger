package com.iamcesarcuellar.ledger.ledger;

import io.swagger.v3.oas.annotations.media.Schema;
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
    record Total(
            @Schema(description = "The currency, by its ISO 4217 code.")
            String currency,

            @Schema(
                    description = "What the debit lines of the seal's entries add up to in this currency, in "
                            + "the minor unit of its currency.")
            long debits,

            @Schema(
                    description = "What the credit lines of the seal's entries add up to in this currency, in "
                            + "the minor unit of its currency; always equal to `debits`.")
            long credits) {}

    /** How many entries wait for a seal, how many lines they have, and the instant of the oldest (null when none). */
    record Waiting(
            @Schema(description = "How many of the organization's entries no seal holds yet.")
            long entries,

            @Schema(description = "How many lines those entries have.")
            long lines,

            @Schema(description = "When the oldest of those entries was recorded; null when no entry waits.")
            Instant oldestRecordedAt) {}

    /**
     * The result of recomputing an organization's chain: {@code intact} when every seal matches, otherwise
     * {@code firstMismatch} is the first seal that does not, and {@code mismatches} every finding (at most 100). Warnings
     * do not break the chain: an entry sealed after the seal before its own was made by more than the margin.
     */
    record Verification(
            @Schema(description = "The organization's identifier.")
            UUID organizationId,

            @Schema(description = "When the verification ended.")
            Instant verifiedAt,

            @Schema(
                    description = "Whether every seal matches its entries and the chain: true when "
                            + "`mismatches` is empty. Warnings do not make it false.")
            boolean intact,

            @Schema(description = "How many seals the organization has.")
            long seals,

            @Schema(description = "How many of the entries the seals list are still in the ledger.")
            long entries,

            @Schema(description = "How many lines those entries have now.")
            long lines,

            @Schema(description = "The number of the last seal kept; null when the organization has no seal.")
            Long lastNumber,

            @Schema(
                    description = "The chained fingerprint of the last seal kept, in hexadecimal; null when "
                            + "the organization has no seal.")
            String lastSha256,

            @Schema(description = "The first finding of `mismatches`; null when the chain is intact.")
            Mismatch firstMismatch,

            @Schema(
                    description = "The findings, in the order of the seals, at most 100; empty when the chain "
                            + "is intact.")
            List<Mismatch> mismatches,

            @Schema(
                    description = "The entries sealed late, in the order of the seals, at most 100. They do "
                            + "not break the chain.")
            List<Warning> warnings,

            @Schema(description = "What waits for a seal, read in the same snapshot.")
            Waiting waiting) {}

    /**
     * One finding: {@code problem} is seal_altered (the seal's own fields no longer give its fingerprint),
     * chain_broken (it does not name the fingerprint of the seal before it, or a number is missing), entry_changed,
     * entry_missing, entry_extra (an entry the database places in this seal that it does not list), entry_unplaced (an
     * entry it lists that the database no longer places in it), totals_changed or head_mismatch.
     */
    record Mismatch(
            @Schema(
                    description = "The number of the seal the finding is about; for `head_mismatch`, the "
                            + "number of the last seal kept, 0 when there is none.")
            long sealNumber,

            @Schema(
                    description = "What does not match. `seal_altered`: the seal's own fields, or the digests "
                            + "it keeps of its entries, no longer give its fingerprints, or it names a version "
                            + "of the text form that this version does not know; `chain_broken`: the seal does "
                            + "not name the fingerprint of the seal before it, or seals are missing before it; "
                            + "`entry_changed`: an entry is not as it was sealed; `entry_missing`: an entry of "
                            + "the seal is no longer in the ledger; `entry_extra`: the ledger places an entry "
                            + "in the seal that the seal does not list; `entry_unplaced`: the seal lists an "
                            + "entry that the ledger no longer places in it; `totals_changed`: what the "
                            + "seal's entries move is not what the seal kept; `head_mismatch`: the "
                            + "organization's chain names another last seal or fingerprint than the last "
                            + "seal kept.",
                    allowableValues = {
                        "seal_altered",
                        "chain_broken",
                        "entry_changed",
                        "entry_missing",
                        "entry_extra",
                        "entry_unplaced",
                        "totals_changed",
                        "head_mismatch"
                    })
            String problem,

            @Schema(description = "The entry the finding is about; null when it is about the seal itself.")
            UUID entryId,

            @Schema(description = "The finding, in an English sentence.")
            String detail) {}

    /** {@code problem} is late_entry. */
    record Warning(
            @Schema(description = "The number of the seal that holds the entry.")
            long sealNumber,

            @Schema(
                    description = "Always `late_entry`: the entry was recorded more than a margin (1 minute "
                            + "unless configured otherwise) before the previous seal was made, which did not "
                            + "take it.")
            String problem,

            @Schema(description = "The late entry's identifier.")
            UUID entryId,

            @Schema(description = "When the entry was recorded.")
            Instant recordedAt,

            @Schema(description = "When the previous seal was made.")
            Instant previousSealedAt) {}
}
