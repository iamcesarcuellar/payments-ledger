package com.iamcesarcuellar.ledger.accounts;

import java.util.Optional;
import java.util.UUID;

/** How other modules find the system accounts they post to: by purpose and currency, never by code. */
public interface SystemAccounts {

    /** The posting account with that purpose in that currency, such as the rail clearing account in COP. */
    Optional<UUID> posting(UUID organizationId, AccountPurpose purpose, String currency);

    /** The group with that purpose, such as the group of customer wallets. */
    Optional<UUID> group(UUID organizationId, AccountPurpose purpose);
}
