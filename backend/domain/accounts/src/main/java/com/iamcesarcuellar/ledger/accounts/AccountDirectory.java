package com.iamcesarcuellar.ledger.accounts;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * How other modules read accounts: the ledger, to check the accounts an entry names and to name them
 * in its answers, and its reports, to walk the chart. Reads take no lock; a caller that must see the latest status reads
 * after taking its own locks (ADR 44).
 */
public interface AccountDirectory {

    /** The organization's accounts with these identifiers; identifiers of other organizations or of nothing are left out. */
    Map<UUID, AccountSummary> find(UUID organizationId, Collection<UUID> accountIds);

    /**
     * The organization's whole chart in one currency, ordered by code: every group, and every posting account of that
     * currency, wallets' accounts included. In the caller's transaction, so that a report reads it in its own snapshot.
     */
    List<ChartAccount> chart(UUID organizationId, String currency);
}
