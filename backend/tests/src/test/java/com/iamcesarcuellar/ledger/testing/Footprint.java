package com.iamcesarcuellar.ledger.testing;

import java.util.UUID;

/**
 * What an organization has written: its entries, lines, holds, events and idempotency keys, and the sum of its balances'
 * running totals. A refused operation must leave it as it was ("a rejected operation leaves nothing written").
 */
public record Footprint(long entries, long lines, long holds, long events, long keys, long totals, long held) {

    public static Footprint of(UUID organizationId) {
        return TestApplication.jdbc()
                .sql("""
                        SELECT (SELECT count(*) FROM ledger.entries WHERE organization_id = :org) AS entries,
                               (SELECT count(*) FROM ledger.entry_lines WHERE organization_id = :org) AS lines,
                               (SELECT count(*) FROM ledger.holds WHERE organization_id = :org) AS holds,
                               (SELECT count(*) FROM common.outbox WHERE organization_id = :org) AS events,
                               (SELECT count(*) FROM common.idempotency_keys
                                WHERE scope_kind = 'organization' AND scope_id = :org) AS keys,
                               (SELECT coalesce(sum(debits + credits), 0) FROM ledger.balances WHERE organization_id = :org)
                                   AS totals,
                               (SELECT coalesce(sum(held), 0) FROM ledger.balances WHERE organization_id = :org) AS held""")
                .param("org", organizationId)
                .query((row, number) -> new Footprint(
                        row.getLong("entries"),
                        row.getLong("lines"),
                        row.getLong("holds"),
                        row.getLong("events"),
                        row.getLong("keys"),
                        row.getLong("totals"),
                        row.getLong("held")))
                .single();
    }
}
