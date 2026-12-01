package com.iamcesarcuellar.ledger.accounts;

import java.util.UUID;

/**
 * What other modules read about an account: enough to post to it and to name it. {@code currency} is
 * empty for groups, {@code purpose} for accounts that are not system accounts, and {@code walletId} for
 * accounts that do not belong to a wallet.
 */
public record AccountSummary(
        UUID id,
        String code,
        String name,
        AccountType type,
        AccountKind kind,
        String currency,
        AccountOrigin origin,
        AccountPurpose purpose,
        AccountStatus status,
        UUID walletId) {

    public boolean isPosting() {
        return kind == AccountKind.POSTING;
    }

    public boolean isActive() {
        return status == AccountStatus.ACTIVE;
    }
}
