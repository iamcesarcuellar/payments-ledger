package com.iamcesarcuellar.ledger.accounts;

/**
 * The balance of a posting account, in integers of its currency's minor unit: the totals of its debit
 * and credit lines, and the balance on its normal side (debits minus credits for assets and expenses,
 * credits minus debits for the rest).
 */
public record Balance(long debits, long credits, long balance) {

    public static final Balance ZERO = new Balance(0, 0, 0);

    public boolean isZero() {
        return balance == 0;
    }
}
