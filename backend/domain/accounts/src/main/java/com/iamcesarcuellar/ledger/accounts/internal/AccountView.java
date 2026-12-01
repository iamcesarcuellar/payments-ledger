package com.iamcesarcuellar.ledger.accounts.internal;

import com.iamcesarcuellar.ledger.accounts.AccountKind;
import com.iamcesarcuellar.ledger.accounts.AccountOrigin;
import com.iamcesarcuellar.ledger.accounts.AccountPurpose;
import com.iamcesarcuellar.ledger.accounts.AccountStatus;
import com.iamcesarcuellar.ledger.accounts.AccountType;
import com.iamcesarcuellar.ledger.accounts.BalanceConstraint;
import com.iamcesarcuellar.ledger.accounts.NormalSide;
import java.time.Instant;
import java.util.UUID;

/**
 * An account of the active organization. {@code currency} is empty for groups; {@code purpose} is set
 * only on system accounts; {@code closedAt} only while the account is closed.
 */
public record AccountView(
        UUID id,
        String code,
        String name,
        AccountType type,
        NormalSide normalSide,
        AccountKind kind,
        String currency,
        UUID parentId,
        BalanceConstraint balanceConstraint,
        AccountOrigin origin,
        AccountPurpose purpose,
        AccountStatus status,
        Instant createdAt,
        Instant closedAt) {

    public boolean isActive() {
        return status == AccountStatus.ACTIVE;
    }

    public boolean isGroup() {
        return kind == AccountKind.GROUP;
    }

    /** Wallet groups hold only wallet accounts; the database enforces the same rule. */
    public boolean holdsWallets() {
        return purpose == AccountPurpose.CUSTOMER_WALLETS || purpose == AccountPurpose.MERCHANT_WALLETS;
    }
}
