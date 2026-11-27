package com.iamcesarcuellar.ledger.reconciliation.internal;

import com.iamcesarcuellar.ledger.accounts.AccountPurpose;
import com.iamcesarcuellar.ledger.accounts.SystemAccounts;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * The system accounts reconciliation needs, by organization: the rail clearing account it reconciles (1100), and the two
 * accounts its adjustments use, unidentified rail funds (2800) and reconciliation adjustments (5300), all in COP. System
 * accounts never change, so each is looked up once and kept.
 */
@Component
public class ClearingAccounts {

    static final String CURRENCY = "COP";

    private final SystemAccounts accounts;
    private final Map<String, UUID> known = new ConcurrentHashMap<>();

    public ClearingAccounts(SystemAccounts accounts) {
        this.accounts = accounts;
    }

    /** The organization's rail clearing account in COP, if its chart has one. */
    public Optional<UUID> clearing(UUID organizationId) {
        return find(organizationId, AccountPurpose.RAIL_CLEARING);
    }

    Optional<UUID> unidentifiedFunds(UUID organizationId) {
        return find(organizationId, AccountPurpose.UNIDENTIFIED_RAIL_FUNDS);
    }

    Optional<UUID> adjustments(UUID organizationId) {
        return find(organizationId, AccountPurpose.RECONCILIATION_ADJUSTMENTS);
    }

    private Optional<UUID> find(UUID organizationId, AccountPurpose purpose) {
        String key = organizationId + "/" + purpose.code();
        UUID cached = known.get(key);
        if (cached != null) {
            return Optional.of(cached);
        }
        Optional<UUID> found = accounts.posting(organizationId, purpose, CURRENCY);
        found.ifPresent(id -> known.put(key, id));
        return found;
    }
}
