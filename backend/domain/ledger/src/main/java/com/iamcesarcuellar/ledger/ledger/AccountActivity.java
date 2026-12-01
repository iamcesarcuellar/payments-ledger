package com.iamcesarcuellar.ledger.ledger;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * What the ledger tells another module about one account over a period [from, to), without its reading the ledger's
 * tables (ADR 105): the balance before the period, every line of the period with what its entry comes from (and, for the
 * capture of a hold, what that hold comes from), the balance at the end, and what holds of one origin keep apart at the
 * end. Balances are on the account's normal side. It reads in the caller's transaction, which a report opens in one
 * snapshot, and locks nothing.
 */
public interface AccountActivity {

    /**
     * The account's activity; {@code to} null runs until the caller's snapshot, and then {@code ledgerBalance} is the
     * account's materialized balance in that snapshot, which must equal {@code closingBalance}. {@code heldOrigin} names
     * the type of origin whose active holds at the end are added up, such as incoming_payment for a release schedule.
     */
    Activity read(UUID organizationId, UUID accountId, Instant from, Instant to, String heldOrigin);

    record Activity(
            String normalSide,
            long openingBalance,
            long closingBalance,
            Long ledgerBalance,
            List<ActivityLine> lines,
            long heldAtEnd,
            int holdsAtEnd) {}

    /** A line of the period. {@code holdOrigin} is what the captured hold comes from, for a capture's line. */
    record ActivityLine(
            UUID entryId,
            int lineNumber,
            EntryKind kind,
            Origin origin,
            Origin holdOrigin,
            Side side,
            long amount,
            Instant recordedAt) {}
}
