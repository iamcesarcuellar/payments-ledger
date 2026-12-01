package com.iamcesarcuellar.ledger.ledger.internal;

import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.ledger.LedgerTurnover;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * The ledger's side of {@link LedgerTurnover}, in explicit SQL: one statement reads the account's lines on both sides of
 * the cut (entry identifiers carry their instant, so the cut is a bound on the account's index of lines) and its balance
 * with its pending deltas. Nothing is locked.
 */
@Service
public class TurnoverService implements LedgerTurnover {

    private final JdbcClient jdbc;

    public TurnoverService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Split split(UUID organizationId, UUID accountId, Instant cut) {
        return jdbc.sql("""
                        SELECT coalesce(sum(l.amount) FILTER (WHERE l.side = 'debit' AND l.entry_id < :cut), 0) AS debits_before,
                               coalesce(sum(l.amount) FILTER (WHERE l.side = 'credit' AND l.entry_id < :cut), 0) AS credits_before,
                               coalesce(sum(l.amount) FILTER (WHERE l.side = 'debit' AND l.entry_id >= :cut), 0) AS debits_from,
                               coalesce(sum(l.amount) FILTER (WHERE l.side = 'credit' AND l.entry_id >= :cut), 0) AS credits_from,
                               (SELECT b.debits + coalesce((SELECT sum(d.amount) FROM ledger.balance_deltas d
                                        WHERE d.account_id = b.account_id AND d.side = 'debit'), 0)
                                FROM ledger.balances b WHERE b.account_id = :account) AS balance_debits,
                               (SELECT b.credits + coalesce((SELECT sum(d.amount) FROM ledger.balance_deltas d
                                        WHERE d.account_id = b.account_id AND d.side = 'credit'), 0)
                                FROM ledger.balances b WHERE b.account_id = :account) AS balance_credits
                        FROM ledger.entry_lines l
                        WHERE l.account_id = :account AND l.organization_id = :organizationId""")
                .param("cut", Ids.lowestAt(cut))
                .param("account", accountId)
                .param("organizationId", organizationId)
                .query((rs, row) -> new Split(
                        rs.getLong("debits_before"),
                        rs.getLong("credits_before"),
                        rs.getLong("debits_from"),
                        rs.getLong("credits_from"),
                        rs.getLong("balance_debits"),
                        rs.getLong("balance_credits")))
                .single();
    }
}
