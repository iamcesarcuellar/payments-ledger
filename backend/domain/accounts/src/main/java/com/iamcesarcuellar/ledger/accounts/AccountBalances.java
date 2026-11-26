package com.iamcesarcuellar.ledger.accounts;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Balances of posting accounts, which the ledger keeps. Declared here and implemented by the ledger
 * module, so that accounts can show and check balances without depending on the ledger.
 */
public interface AccountBalances {

    /**
     * The balance of each of these posting accounts of the organization, with what holds set aside of it;
     * unknown identifiers are left out.
     */
    Map<UUID, Balance> of(UUID organizationId, Collection<UUID> accountIds);

    /**
     * For each group, what its own posting accounts (not those of its subgroups) hold together, per
     * currency, balance and held alike. It reads every posting account of the organization, wallets included.
     */
    Map<UUID, List<CurrencyBalance>> totalsByGroup(UUID organizationId);

    /**
     * Locks the account's balance until the transaction ends and returns it. Called before closing a
     * posting account: entries and holds already being recorded on it finish first, and none starts until
     * the transaction ends, so a zero balance stays zero, holding nothing, while the account closes.
     */
    Balance lockForClosing(UUID organizationId, UUID accountId);
}
