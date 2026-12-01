package com.iamcesarcuellar.ledger.ledger.events;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.time.Instant;
import java.util.UUID;

/**
 * The body of {@code movement.recorded}, version 1: one line of a journal entry, the movement of one account. Its key is
 * the account. Every line of every entry has exactly one such event, written with the entry.
 *
 * @param entryId    the entry, whose identifier is time-ordered and carries {@code recordedAt}
 * @param lineNumber the line's number in its entry, from 1
 * @param lineCount  how many lines the entry has
 * @param side       debit or credit
 * @param amount     a positive integer of the currency's minor unit
 * @param entryKind  why the entry exists: manual, reversal, hold_capture, incoming_payment, ...
 * @param origin     the operation the entry comes from, or null for manual entries and reversals
 * @param reverses   the entry a reversal undoes, or null
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record MovementRecorded(
        UUID entryId,
        int lineNumber,
        int lineCount,
        UUID accountId,
        String side,
        long amount,
        String currency,
        String entryKind,
        OriginRef origin,
        UUID reverses,
        Instant recordedAt) {

    /** The operation an entry or a hold comes from: its type and its identifier in the module that owns it. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record OriginRef(String type, UUID id) {}
}
