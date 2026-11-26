package com.iamcesarcuellar.ledger.accounts.internal;

import com.iamcesarcuellar.ledger.accounts.AccountPurpose;
import com.iamcesarcuellar.ledger.accounts.SystemAccounts;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SystemAccountLookup implements SystemAccounts {

    private final AccountRepository accounts;

    public SystemAccountLookup(AccountRepository accounts) {
        this.accounts = accounts;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UUID> posting(UUID organizationId, AccountPurpose purpose, String currency) {
        return accounts.findPosting(organizationId, purpose, currency).map(AccountView::id);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UUID> group(UUID organizationId, AccountPurpose purpose) {
        return accounts.findGroup(organizationId, purpose).map(AccountView::id);
    }
}
