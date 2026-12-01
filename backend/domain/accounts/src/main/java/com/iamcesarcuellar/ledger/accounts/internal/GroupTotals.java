package com.iamcesarcuellar.ledger.accounts.internal;

import com.iamcesarcuellar.ledger.accounts.CurrencyBalance;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Rolls the totals of each group's own posting accounts up the tree of the chart: a group holds what its
 * posting accounts hold plus what its subgroups hold, currency by currency, balance and held alike. Sums
 * overflow loudly (Math.addExact), never silently.
 */
final class GroupTotals {

    private GroupTotals() {}

    static Map<UUID, List<CurrencyBalance>> rollUp(List<AccountView> chart, Map<UUID, List<CurrencyBalance>> direct) {
        Map<UUID, List<UUID>> childGroups = new HashMap<>();
        for (AccountView account : chart) {
            if (account.isGroup() && account.parentId() != null) {
                childGroups
                        .computeIfAbsent(account.parentId(), parent -> new ArrayList<>())
                        .add(account.id());
            }
        }
        Map<UUID, Map<String, CurrencyBalance>> sums = new HashMap<>();
        for (AccountView account : chart) {
            if (account.isGroup()) {
                sum(account.id(), childGroups, direct, sums);
            }
        }
        Map<UUID, List<CurrencyBalance>> totals = new HashMap<>();
        sums.forEach((groupId, byCurrency) -> totals.put(groupId, List.copyOf(byCurrency.values())));
        return totals;
    }

    private static Map<String, CurrencyBalance> sum(
            UUID groupId,
            Map<UUID, List<UUID>> childGroups,
            Map<UUID, List<CurrencyBalance>> direct,
            Map<UUID, Map<String, CurrencyBalance>> sums) {
        Map<String, CurrencyBalance> known = sums.get(groupId);
        if (known != null) {
            return known;
        }
        Map<String, CurrencyBalance> byCurrency = new TreeMap<>();
        for (CurrencyBalance own : direct.getOrDefault(groupId, List.of())) {
            byCurrency.merge(own.currency(), own, CurrencyBalance::plus);
        }
        for (UUID child : childGroups.getOrDefault(groupId, List.of())) {
            sum(child, childGroups, direct, sums)
                    .values()
                    .forEach(total -> byCurrency.merge(total.currency(), total, CurrencyBalance::plus));
        }
        sums.put(groupId, byCurrency);
        return byCurrency;
    }
}
