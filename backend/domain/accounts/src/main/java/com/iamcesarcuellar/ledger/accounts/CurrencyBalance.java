package com.iamcesarcuellar.ledger.accounts;

/** What the posting accounts of a group hold together in one currency, on the group's normal side. */
public record CurrencyBalance(String currency, long balance) {
}
