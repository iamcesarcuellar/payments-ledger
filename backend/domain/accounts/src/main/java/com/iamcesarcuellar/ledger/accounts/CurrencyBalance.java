package com.iamcesarcuellar.ledger.accounts;

/**
 * What the posting accounts of a group hold together in one currency: their balance on the group's normal
 * side and what holds set aside of it. Sums overflow loudly (Math.addExact), never silently.
 */
public record CurrencyBalance(String currency, long balance, long held) {

    public long available() {
        return balance - held;
    }

    /** Both totals added, in the same currency. */
    public CurrencyBalance plus(CurrencyBalance other) {
        return new CurrencyBalance(currency, Math.addExact(balance, other.balance), Math.addExact(held, other.held));
    }
}
