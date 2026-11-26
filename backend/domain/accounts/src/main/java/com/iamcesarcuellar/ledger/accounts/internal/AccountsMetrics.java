package com.iamcesarcuellar.ledger.accounts.internal;

import com.iamcesarcuellar.ledger.accounts.AccountOrigin;
import com.iamcesarcuellar.ledger.accounts.HolderKind;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Business counters of the module. They move only when the transaction that created the rows commits. */
@Component
public class AccountsMetrics {

    private final MeterRegistry meters;

    public AccountsMetrics(MeterRegistry meters) {
        this.meters = meters;
    }

    void accountsCreated(AccountOrigin origin, int count) {
        if (count > 0) {
            afterCommit(() -> Counter.builder("ledger.accounts.created")
                    .description("Ledger accounts created, by origin")
                    .tag("origin", origin.code())
                    .register(meters)
                    .increment(count));
        }
    }

    void walletCreated(HolderKind holderKind, String currency) {
        afterCommit(() -> Counter.builder("ledger.accounts.wallets.created")
                .description("Wallets created, by holder kind and currency")
                .tag("holder.kind", holderKind.code())
                .tag("currency", currency)
                .register(meters)
                .increment());
    }

    private static void afterCommit(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            action.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }
}
