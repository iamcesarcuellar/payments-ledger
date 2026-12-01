package com.iamcesarcuellar.ledger.accounts.internal;

import com.iamcesarcuellar.ledger.accounts.AccountKind;
import com.iamcesarcuellar.ledger.accounts.AccountOrigin;
import com.iamcesarcuellar.ledger.accounts.AccountPurpose;
import com.iamcesarcuellar.ledger.accounts.AccountType;
import com.iamcesarcuellar.ledger.accounts.BalanceConstraint;
import java.util.UUID;

/** An account about to be written. Every account starts active. */
record NewAccount(
        UUID id,
        UUID organizationId,
        String code,
        String name,
        AccountType type,
        AccountKind kind,
        String currency,
        UUID parentId,
        BalanceConstraint balanceConstraint,
        AccountOrigin origin,
        AccountPurpose purpose) {}
