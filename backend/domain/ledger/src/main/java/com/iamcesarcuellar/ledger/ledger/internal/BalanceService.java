package com.iamcesarcuellar.ledger.ledger.internal;

import com.iamcesarcuellar.ledger.accounts.AccountBalances;
import com.iamcesarcuellar.ledger.accounts.Balance;
import com.iamcesarcuellar.ledger.accounts.CurrencyBalance;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** The ledger's side of {@link AccountBalances}: what the accounts module shows and checks before closing. */
@Service
public class BalanceService implements AccountBalances {

    private final BalanceRepository balances;

    public BalanceService(BalanceRepository balances) {
        this.balances = balances;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, Balance> of(UUID organizationId, Collection<UUID> accountIds) {
        return balances.current(organizationId, accountIds);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, List<CurrencyBalance>> totalsByGroup(UUID organizationId) {
        return balances.totalsByParent(organizationId);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Balance lockForClosing(UUID organizationId, UUID accountId) {
        return balances.lockForClosing(organizationId, accountId);
    }
}
