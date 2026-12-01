package com.iamcesarcuellar.ledger.accounts;

import java.time.Instant;
import java.util.UUID;

/**
 * Published when a posting account is created (a system account of the chart, an account of the
 * organization's own or a wallet's account), inside the creating transaction and after the account's
 * row is written. Listeners run synchronously in that transaction: the ledger opens the account's
 * balance there, so no posting account exists without one. Every value here is fixed for the life of
 * the account.
 */
public record PostingAccountOpened(
        UUID organizationId,
        UUID accountId,
        UUID parentId,
        String currency,
        AccountOrigin origin,
        NormalSide normalSide,
        BalanceConstraint balanceConstraint,
        Instant openedAt) {}
