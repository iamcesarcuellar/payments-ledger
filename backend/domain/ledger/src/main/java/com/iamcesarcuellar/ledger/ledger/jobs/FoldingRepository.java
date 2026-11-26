package com.iamcesarcuellar.ledger.ledger.jobs;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The SQL of the folding job, which owns nothing but this: it takes pending deltas in batches, adds
 * them to their balances and deletes them, all in one transaction.
 */
class FoldingRepository {

    /** What a batch adds to one balance. */
    record FoldedTotal(UUID accountId, long debits, long credits, int deltas) {
    }

    /** How many deltas wait (counted up to a cap) and when the oldest was recorded. */
    record Pending(long count, Instant oldest) {
    }

    static final int COUNT_CAP = 1_000_000;

    private final JdbcClient jdbc;

    FoldingRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Deletes up to {@code limit} pending deltas, oldest first, skipping those another folder holds, and
     * returns their totals per account in account order. Entries only ever insert deltas, so folders and
     * entries never wait for each other here.
     */
    List<FoldedTotal> takeBatch(int limit) {
        return jdbc.sql("""
                        WITH picked AS (
                            SELECT entry_id, line_no FROM ledger.balance_deltas
                            ORDER BY entry_id, line_no
                            LIMIT :limit
                            FOR UPDATE SKIP LOCKED
                        ), folded AS (
                            DELETE FROM ledger.balance_deltas d USING picked p
                            WHERE d.entry_id = p.entry_id AND d.line_no = p.line_no
                            RETURNING d.account_id, d.side, d.amount
                        )
                        SELECT account_id,
                               coalesce(sum(amount) FILTER (WHERE side = 'debit'), 0) AS debits,
                               coalesce(sum(amount) FILTER (WHERE side = 'credit'), 0) AS credits,
                               count(*) AS deltas
                        FROM folded
                        GROUP BY account_id
                        ORDER BY account_id""")
                .param("limit", limit)
                .query((rs, row) -> new FoldedTotal(rs.getObject("account_id", UUID.class), rs.getLong("debits"),
                        rs.getLong("credits"), rs.getInt("deltas")))
                .list();
    }

    /** Called in account order by every folder, so two folders lock shared balances in the same order. */
    void add(FoldedTotal total, Instant now) {
        jdbc.sql("""
                        UPDATE ledger.balances SET debits = debits + :debits, credits = credits + :credits, updated_at = :now
                        WHERE account_id = :accountId""")
                .param("accountId", total.accountId())
                .param("debits", total.debits())
                .param("credits", total.credits())
                .param("now", now.atOffset(ZoneOffset.UTC))
                .update();
    }

    Pending pending() {
        return jdbc.sql("""
                        SELECT (SELECT count(*) FROM (SELECT 1 FROM ledger.balance_deltas LIMIT :cap) capped) AS pending,
                               (SELECT created_at FROM ledger.balance_deltas ORDER BY entry_id, line_no LIMIT 1) AS oldest""")
                .param("cap", COUNT_CAP)
                .query((rs, row) -> {
                    OffsetDateTime oldest = rs.getObject("oldest", OffsetDateTime.class);
                    return new Pending(rs.getLong("pending"), oldest == null ? null : oldest.toInstant());
                })
                .single();
    }
}
