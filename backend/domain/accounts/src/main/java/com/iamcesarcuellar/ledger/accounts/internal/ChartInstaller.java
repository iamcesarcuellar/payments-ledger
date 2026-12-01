package com.iamcesarcuellar.ledger.accounts.internal;

import com.iamcesarcuellar.ledger.accounts.AccountKind;
import com.iamcesarcuellar.ledger.accounts.AccountOrigin;
import com.iamcesarcuellar.ledger.accounts.BalanceConstraint;
import com.iamcesarcuellar.ledger.common.ids.Ids;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Writes the system accounts of {@link StarterChart} into an organization's chart. */
@Component
public class ChartInstaller {

    private final ChartRepository charts;
    private final AccountRepository accounts;
    private final AccountOpener opener;
    private final AccountsMetrics metrics;

    public ChartInstaller(
            ChartRepository charts, AccountRepository accounts, AccountOpener opener, AccountsMetrics metrics) {
        this.charts = charts;
        this.accounts = accounts;
        this.opener = opener;
        this.metrics = metrics;
    }

    /** The chart of a new organization, written inside the transaction that creates the organization. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void installStarterChart(UUID organizationId, Instant now) {
        charts.insert(organizationId, StarterChart.VERSION, now);
        addMissingSystemAccounts(organizationId, now);
    }

    /**
     * Adds every system account the chart lacks, parents before children, and returns how many were
     * added. The caller holds the chart: it is either brand new or locked.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int addMissingSystemAccounts(UUID organizationId, Instant now) {
        Map<String, UUID> existing = accounts.systemAccountIds(organizationId);
        int added = 0;
        for (StarterChart.Entry entry : StarterChart.ENTRIES) {
            String key = StarterChart.key(entry.purpose(), entry.currency());
            if (existing.containsKey(key)) {
                continue;
            }
            UUID parentId = null;
            if (entry.parent() != null) {
                parentId = existing.get(StarterChart.key(entry.parent(), null));
                if (parentId == null) {
                    throw new IllegalStateException("The starter chart lists " + entry.code() + " before its parent");
                }
            }
            UUID id = Ids.newId();
            opener.open(
                    new NewAccount(
                            id,
                            organizationId,
                            entry.code(),
                            entry.name(),
                            entry.type(),
                            entry.isGroup() ? AccountKind.GROUP : AccountKind.POSTING,
                            entry.currency(),
                            parentId,
                            BalanceConstraint.NONE,
                            AccountOrigin.SYSTEM,
                            entry.purpose()),
                    now);
            existing.put(key, id);
            added++;
        }
        metrics.accountsCreated(AccountOrigin.SYSTEM, added);
        return added;
    }
}
