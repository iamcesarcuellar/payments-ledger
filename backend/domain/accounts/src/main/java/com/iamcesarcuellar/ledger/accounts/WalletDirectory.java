package com.iamcesarcuellar.ledger.accounts;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * How other modules read wallets: payments, to take a wallet's keys and to credit what the rail settled.
 * Reads take no lock; a caller that must see the latest status reads after taking its own locks (ADR 44).
 */
public interface WalletDirectory {

    Optional<WalletSummary> find(UUID organizationId, UUID walletId);

    /** The organization's wallets with these identifiers; identifiers of other organizations or of nothing are left out. */
    Map<UUID, WalletSummary> find(UUID organizationId, Collection<UUID> walletIds);
}
