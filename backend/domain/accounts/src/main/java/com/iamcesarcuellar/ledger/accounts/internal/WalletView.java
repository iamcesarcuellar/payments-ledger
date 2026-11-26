package com.iamcesarcuellar.ledger.accounts.internal;

import com.iamcesarcuellar.ledger.accounts.AccountStatus;
import java.time.Instant;
import java.util.UUID;

/** A wallet: its holder and the ledger account that holds their money. The wallet's status is the account's. */
public record WalletView(UUID id, String currency, HolderView holder, AccountView account, Instant createdAt) {

    public AccountStatus status() {
        return account.status();
    }

    public Instant closedAt() {
        return account.closedAt();
    }
}
