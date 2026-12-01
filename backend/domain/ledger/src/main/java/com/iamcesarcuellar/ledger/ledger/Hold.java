package com.iamcesarcuellar.ledger.ledger;

import java.time.Instant;
import java.util.UUID;

/**
 * A hold: {@code amount} set aside on an account that may not go negative, from {@code createdAt} until it
 * is resolved. While it is active its whole amount is held: the account's balance does not change, and its
 * available balance is lower by that much. A captured hold names the entry that moved {@code capturedAmount}
 * out of the account; what was not captured, and the whole amount of a released or expired hold, became
 * available again at {@code resolvedAt}. {@code resolvedBy} is empty for expiries, which the worker does.
 */
public record Hold(
        UUID id,
        UUID organizationId,
        UUID accountId,
        String currency,
        long amount,
        HoldStatus status,
        String description,
        Instant createdAt,
        UUID createdBy,
        Instant expiresAt,
        Origin origin,
        Instant resolvedAt,
        UUID resolvedBy,
        long capturedAmount,
        UUID captureEntryId) {

    /** What became available again: nothing while active, the rest after a capture, all of it otherwise. */
    public long releasedAmount() {
        return switch (status) {
            case ACTIVE -> 0;
            case CAPTURED -> amount - capturedAmount;
            case RELEASED, EXPIRED -> amount;
        };
    }

    /** Whether the hold's expiry has come at {@code now}, whatever its status says yet. */
    public boolean isDueAt(Instant now) {
        return !now.isBefore(expiresAt);
    }
}
