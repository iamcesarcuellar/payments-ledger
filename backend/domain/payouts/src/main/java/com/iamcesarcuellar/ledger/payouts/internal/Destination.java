package com.iamcesarcuellar.ledger.payouts.internal;

import com.iamcesarcuellar.ledger.accounts.DocumentType;
import com.iamcesarcuellar.ledger.payouts.BankAccountType;
import com.iamcesarcuellar.ledger.payouts.DestinationStatus;
import java.time.Instant;
import java.util.UUID;

/**
 * A bank account a wallet is paid out to, as it was added: the bank (its name as the bank's directory gave it, empty
 * when the directory did not list the code), the account, and the wallet holder's name and document copied then.
 */
public record Destination(
        UUID id,
        UUID organizationId,
        UUID walletId,
        String bankCode,
        String bankName,
        BankAccountType accountType,
        String accountNumber,
        String holderName,
        DocumentType documentType,
        String documentNumber,
        DestinationStatus status,
        Instant createdAt,
        UUID createdBy,
        Instant deactivatedAt,
        UUID deactivatedBy) {

    public boolean isActive() {
        return status == DestinationStatus.ACTIVE;
    }
}
