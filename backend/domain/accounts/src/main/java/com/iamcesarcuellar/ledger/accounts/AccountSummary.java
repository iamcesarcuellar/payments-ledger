package com.iamcesarcuellar.ledger.accounts;

import java.util.UUID;

/**
 * What other modules read about an account: enough to post to it and to name it. {@code currency} is
 * empty for groups and {@code purpose} for accounts that are not system accounts.
 */
public record AccountSummary(UUID id, String code, String name, AccountType type, AccountKind kind, String currency,
        AccountOrigin origin, AccountPurpose purpose, AccountStatus status) {

    public boolean isPosting() {
        return kind == AccountKind.POSTING;
    }

    public boolean isActive() {
        return status == AccountStatus.ACTIVE;
    }
}
