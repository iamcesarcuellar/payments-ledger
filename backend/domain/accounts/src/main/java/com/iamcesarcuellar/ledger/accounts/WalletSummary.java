package com.iamcesarcuellar.ledger.accounts;

import java.util.UUID;

/**
 * What other modules read about a wallet: its ledger account, its currency and status (its account's), and
 * its holder, whose {@code document} is empty until one is given.
 */
public record WalletSummary(
        UUID id,
        UUID organizationId,
        UUID accountId,
        String accountCode,
        String currency,
        AccountStatus status,
        UUID holderId,
        HolderKind holderKind,
        String holderName,
        HolderDocument document) {

    public boolean isActive() {
        return status == AccountStatus.ACTIVE;
    }
}
