package com.iamcesarcuellar.ledger.accounts.internal;

import com.iamcesarcuellar.ledger.accounts.AccountKind;
import com.iamcesarcuellar.ledger.accounts.PostingAccountOpened;
import java.time.Instant;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The single place where accounts are written. A posting account is announced with
 * {@link PostingAccountOpened} in the same transaction, so that the ledger opens its balance with it.
 */
@Component
public class AccountOpener {

    private final AccountRepository accounts;
    private final ApplicationEventPublisher events;

    public AccountOpener(AccountRepository accounts, ApplicationEventPublisher events) {
        this.accounts = accounts;
        this.events = events;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void open(NewAccount account, Instant now) {
        accounts.insert(account, now);
        if (account.kind() == AccountKind.POSTING) {
            events.publishEvent(new PostingAccountOpened(
                    account.organizationId(),
                    account.id(),
                    account.parentId(),
                    account.currency(),
                    account.origin(),
                    account.type().normalSide(),
                    account.balanceConstraint(),
                    now));
        }
    }
}
