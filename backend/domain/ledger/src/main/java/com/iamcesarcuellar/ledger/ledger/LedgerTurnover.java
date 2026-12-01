package com.iamcesarcuellar.ledger.ledger;

import java.time.Instant;
import java.util.UUID;

/**
 * What the ledger tells other modules about an account's lines over time, without their reading its tables: its debits
 * and credits split at an instant (lines of entries recorded before it, and at or after it) and its balance now, all read
 * in one statement of the database, so that the three figures belong to the same moment. Reconciliation compares them
 * with its own copy of the rail's clearing account (ADR 91, 96).
 */
public interface LedgerTurnover {

    /**
     * The account's lines split at {@code cut}, an instant in milliseconds as entries carry it, and its balance now (its
     * materialized totals and its pending deltas), in integers of the account's minor unit.
     */
    Split split(UUID organizationId, UUID accountId, Instant cut);

    /** Debits and credits before the cut and from it, and the balance's debits and credits now. */
    record Split(
            long debitsBefore,
            long creditsBefore,
            long debitsFrom,
            long creditsFrom,
            long balanceDebits,
            long balanceCredits) {

        /** The balance on the debit side: debits minus credits. */
        public long debitBalance() {
            return balanceDebits - balanceCredits;
        }
    }
}
