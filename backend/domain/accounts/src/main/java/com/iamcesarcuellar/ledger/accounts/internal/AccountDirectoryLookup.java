package com.iamcesarcuellar.ledger.accounts.internal;

import com.iamcesarcuellar.ledger.accounts.AccountDirectory;
import com.iamcesarcuellar.ledger.accounts.AccountSummary;
import com.iamcesarcuellar.ledger.accounts.internal.AccountRepository.AccountWithWallet;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AccountDirectoryLookup implements AccountDirectory {

    private final AccountRepository accounts;

    public AccountDirectoryLookup(AccountRepository accounts) {
        this.accounts = accounts;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, AccountSummary> find(UUID organizationId, Collection<UUID> accountIds) {
        Map<UUID, AccountSummary> found = new HashMap<>();
        for (AccountWithWallet row : accounts.findAll(organizationId, accountIds)) {
            AccountView account = row.account();
            found.put(account.id(), new AccountSummary(account.id(), account.code(), account.name(), account.type(),
                    account.kind(), account.currency(), account.origin(), account.purpose(), account.status(),
                    row.walletId()));
        }
        return found;
    }
}
