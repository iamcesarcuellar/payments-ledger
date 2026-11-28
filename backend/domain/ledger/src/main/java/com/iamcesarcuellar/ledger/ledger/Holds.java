package com.iamcesarcuellar.ledger.ledger;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

/**
 * The entry point of holds for every module that sets money aside before it moves (payments, payouts, the
 * release schedule of merchants) and for holds placed by hand. Like {@link Ledger}, it works inside the
 * caller's transaction, which must exist, so that the hold, the caller's own rows and the idempotency key
 * commit or roll back together. Failures are {@link HoldProblems} or {@link LedgerProblems}, thrown before
 * anything is committed. Callers check their own permissions.
 *
 * <p>Locks follow ADR 44: a hold's row before any balance, balances in account order, and every balance a
 * capture touches locked before any of them moves.
 */
public interface Holds {

    /** The shortest life of a hold. */
    Duration MIN_EXPIRY = Duration.ofMinutes(1);
    /** The life of a hold placed without one. */
    Duration DEFAULT_EXPIRY = Duration.ofDays(7);
    /** The longest life of a hold: 30 days of 24 hours. */
    Duration MAX_EXPIRY = Duration.ofDays(30);

    /**
     * Sets {@code amount} aside on an active posting account of the organization that may not go negative,
     * in its currency: the account's balance stays, its available balance goes down by that much, and the
     * database refuses a hold larger than what is available.
     */
    Hold place(NewHold hold);

    /**
     * Captures an active hold, once and before its expiry: records an entry of kind hold_capture that takes
     * the captured amount out of the held account on the side that lowers its balance (a debit when the
     * balance grows on the credit side, as a wallet's does; a credit when it grows on the debit side) and puts
     * it into the destinations on the other side, and releases the whole hold in the same move of the held
     * account's balance, so that what was not captured is available again (ADR 33).
     */
    Hold capture(HoldCapture capture);

    /**
     * Releases an active hold, even past its expiry if the worker has not expired it yet: its whole amount
     * is available again. Releasing a released hold changes nothing and returns it as it is; a captured or
     * expired hold is not released.
     */
    Hold release(UUID organizationId, UUID holdId, UUID releasedBy);

    /**
     * Releases the hold if it is still active, and answers whether this call released it; a hold that ended otherwise
     * (released, captured or expired) is left as it is and answers false. It refuses nothing that way, so a caller
     * inside a larger transaction can go on: a refusal inside it would mark the whole transaction for rollback.
     */
    boolean releaseIfActive(UUID organizationId, UUID holdId, UUID releasedBy);

    /** The hold as it is now, read without a lock: a caller that must resolve it locks it through the calls above. */
    Optional<Hold> find(UUID organizationId, UUID holdId);
}
