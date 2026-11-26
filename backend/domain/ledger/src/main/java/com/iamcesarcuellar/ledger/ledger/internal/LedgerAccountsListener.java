package com.iamcesarcuellar.ledger.ledger.internal;

import com.iamcesarcuellar.ledger.accounts.PostingAccountOpened;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Opens the balance of every new posting account. A plain listener runs inside the transaction that
 * creates the account, so no posting account exists without its balance row.
 */
@Component
public class LedgerAccountsListener {

    private final BalanceRepository balances;

    public LedgerAccountsListener(BalanceRepository balances) {
        this.balances = balances;
    }

    @EventListener
    public void on(PostingAccountOpened event) {
        balances.open(event);
    }
}
