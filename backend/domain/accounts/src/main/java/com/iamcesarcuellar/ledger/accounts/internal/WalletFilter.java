package com.iamcesarcuellar.ledger.accounts.internal;

import com.iamcesarcuellar.ledger.accounts.AccountStatus;
import com.iamcesarcuellar.ledger.accounts.HolderKind;

/**
 * Filters of the wallet list; an empty one matches everything. {@code text} is searched, without
 * regard to case, inside the holder's name and external reference.
 */
public record WalletFilter(HolderKind holderKind, String currency, AccountStatus status, String text) {
}
