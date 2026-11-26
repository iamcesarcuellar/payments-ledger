package com.iamcesarcuellar.ledger.ledger;

import java.util.UUID;

/**
 * The entry point of the ledger for every module that moves money (payments, payouts, fees,
 * reconciliation) and for manual entries. It records inside the caller's transaction, which must exist:
 * the entry, the caller's own rows and the idempotency key commit or roll back together. Failures are
 * {@link LedgerProblems}, thrown before anything is committed. Callers check their own permissions.
 */
public interface Ledger {

    /**
     * Records a balanced entry and moves the balances of its accounts: two or more lines on active posting
     * accounts of the organization, each in its account's currency, debits equal to credits in each
     * currency. An account that may not go negative never has less than nothing available (its balance
     * minus what its holds set aside); the entry is refused instead. Reversals and hold captures have
     * entry points of their own.
     */
    Entry record(NewEntry entry);

    /**
     * Records the reversal of an entry: the same lines with their sides swapped, linked to it. An entry
     * is reversed once, a reversal is never reversed, and the reversal obeys every rule of an entry.
     * Without a description, the reversal takes the original's.
     */
    Entry reverse(UUID organizationId, UUID entryId, UUID recordedBy, String description);
}
