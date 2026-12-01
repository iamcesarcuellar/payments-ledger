package com.iamcesarcuellar.ledger.accounts;

import java.util.UUID;

/**
 * An account of the chart as a report reads it: where it hangs ({@code parentId}, empty for the five classes) and what it
 * is. {@code currency} is empty for groups; {@code walletId} is set for a wallet's account.
 */
public record ChartAccount(
        UUID id,
        UUID parentId,
        String code,
        String name,
        AccountType type,
        AccountKind kind,
        String currency,
        AccountPurpose purpose,
        AccountStatus status,
        UUID walletId) {

    public boolean isPosting() {
        return kind == AccountKind.POSTING;
    }
}
