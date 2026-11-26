package com.iamcesarcuellar.ledger.accounts.internal;

import com.iamcesarcuellar.ledger.accounts.Balance;
import com.iamcesarcuellar.ledger.accounts.CurrencyBalance;
import java.util.List;

/**
 * An account and what it holds: the balance of a posting account, or the totals of a group per
 * currency (its own posting accounts and every subgroup's). Both are empty when the caller may not see
 * balances; a group without money has no totals.
 */
public record AccountWithBalance(AccountView account, Balance balance, List<CurrencyBalance> totals) {
}
