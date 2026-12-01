package com.iamcesarcuellar.ledger.ledger.events;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.iamcesarcuellar.ledger.ledger.events.MovementRecorded.OriginRef;
import java.time.Instant;
import java.util.UUID;

/**
 * The body of the four events of a hold, version 1: {@code hold.placed}, {@code hold.captured}, {@code hold.released}
 * and {@code hold.expired}. Its key is the held account. The hold's description is not part of it: it may name people.
 *
 * @param status         active, captured, released or expired, as the hold is after the change
 * @param amount         what the hold set aside, in minor units
 * @param capturedAmount what a capture took out of the account (zero otherwise)
 * @param releasedAmount what became available again (zero while active)
 * @param captureEntryId the entry of the capture, or null
 * @param resolvedAt     when the hold was captured, released or expired; null while active
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record HoldChanged(
        UUID holdId,
        UUID accountId,
        String status,
        long amount,
        String currency,
        Instant createdAt,
        Instant expiresAt,
        OriginRef origin,
        long capturedAmount,
        long releasedAmount,
        UUID captureEntryId,
        Instant resolvedAt) {}
