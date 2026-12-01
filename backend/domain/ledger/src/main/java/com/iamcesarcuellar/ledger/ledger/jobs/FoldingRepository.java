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

    /**
     * What a batch adds to one balance. A total that does not fit (it would take the balance past the turnover limit)
     * is not folded: its deltas stay pending, and the folder stops the folding of that account (ADR 132).
     */
    record FoldedTotal(UUID accountId, long debits, long credits, int deltas, boolean fits) {}

    /**
     * How many deltas wait (counted up to a cap), when the oldest was recorded, and how many accounts have their
     * folding stopped.
     */
    record Pending(long count, Instant oldest, long stopped) {}

    static final int COUNT_CAP = 1_000_000;

    private final JdbcClient jdbc;

    FoldingRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Takes up to {@code limit} pending deltas, oldest first, skipping those another folder holds and those of the
     * accounts whose folding is stopped, and returns their totals per account in account order. The deltas of the totals
     * that fit are deleted; those of a total that would take its balance past the turnover limit stay. Entries only ever
     * insert deltas, so folders and entries never wait for each other here.
     */
    List<FoldedTotal> takeBatch(int limit) {
        return jdbc.sql("""
                        WITH picked AS (
                            SELECT d.entry_id, d.line_no, d.account_id, d.side, d.amount FROM ledger.balance_deltas d
                            WHERE NOT EXISTS (SELECT 1 FROM ledger.balances s
                                WHERE s.account_id = d.account_id AND s.folding_stopped_at IS NOT NULL)
                            ORDER BY d.entry_id, d.line_no
                            LIMIT :limit
                            FOR UPDATE OF d SKIP LOCKED
                        ), totals AS (
                            SELECT account_id,
                                   coalesce(sum(amount) FILTER (WHERE side = 'debit'), 0) AS debits,
                                   coalesce(sum(amount) FILTER (WHERE side = 'credit'), 0) AS credits,
                                   count(*) AS deltas
                            FROM picked
                            GROUP BY account_id
                        ), checked AS (
                            SELECT t.account_id, t.debits, t.credits, t.deltas,
                                   b.debits + t.debits <= 9007199254740991 AND b.credits + t.credits <= 9007199254740991
                                       AS fits
                            FROM totals t JOIN ledger.balances b ON b.account_id = t.account_id
                        ), folded AS (
                            DELETE FROM ledger.balance_deltas d USING picked p, checked c
                            WHERE d.entry_id = p.entry_id AND d.line_no = p.line_no AND c.account_id = p.account_id
                                AND c.fits
                        )
                        SELECT account_id, debits, credits, deltas, fits FROM checked ORDER BY account_id""")
                .param("limit", limit)
                .query((rs, row) -> {
                    boolean fits = rs.getBoolean("fits");
                    return new FoldedTotal(
                            rs.getObject("account_id", UUID.class),
                            fits ? rs.getLong("debits") : 0,
                            fits ? rs.getLong("credits") : 0,
                            rs.getInt("deltas"),
                            fits);
                })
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

    /**
     * Stops the folding of an account whose pending deltas do not fit; called in the same account order as
     * {@link #add}. It answers whether this call stopped it.
     */
    boolean stop(UUID accountId, Instant now) {
        return jdbc.sql("""
                        UPDATE ledger.balances SET folding_stopped_at = :now, updated_at = :now
                        WHERE account_id = :accountId AND folding_stopped_at IS NULL""")
                        .param("accountId", accountId)
                        .param("now", now.atOffset(ZoneOffset.UTC))
                        .update()
                == 1;
    }

    Pending pending() {
        return jdbc.sql("""
                        SELECT (SELECT count(*) FROM (SELECT 1 FROM ledger.balance_deltas LIMIT :cap) capped) AS pending,
                               (SELECT created_at FROM ledger.balance_deltas ORDER BY entry_id, line_no LIMIT 1) AS oldest,
                               (SELECT count(*) FROM ledger.balances WHERE folding_stopped_at IS NOT NULL) AS stopped""")
                .param("cap", COUNT_CAP)
                .query((rs, row) -> {
                    OffsetDateTime oldest = rs.getObject("oldest", OffsetDateTime.class);
                    return new Pending(
                            rs.getLong("pending"), oldest == null ? null : oldest.toInstant(), rs.getLong("stopped"));
                })
                .single();
    }
}
