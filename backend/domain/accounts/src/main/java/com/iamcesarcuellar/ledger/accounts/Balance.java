package com.iamcesarcuellar.ledger.accounts;

/**
 * The balance of a posting account, in integers of its currency's minor unit: the totals of its debit
 * and credit lines, the balance on its normal side (debits minus credits for assets and expenses, credits
 * minus debits for the rest), and what holds set aside of it. The available balance is the balance minus
 * what is held; only accounts that may not go negative hold anything, and theirs is never below zero.
 */
public record Balance(long debits, long credits, long balance, long held) {

    public static final Balance ZERO = new Balance(0, 0, 0, 0);

    public long available() {
        return balance - held;
    }

    /** A zero balance holds nothing: what is held never exceeds the balance. */
    public boolean isZero() {
        return balance == 0;
    }
}
