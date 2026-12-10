package com.iamcesarcuellar.ledger.ledger.internal;

import com.iamcesarcuellar.ledger.ledger.EntryOrigins;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * What the ledger's invariants read (ADR 115), in plain statements over its own schema, in the evaluation's read-only
 * snapshot: never a lock, never another module's table. Most statements walk the organization's whole history; that is
 * the cost of an evaluation, said in the ADR.
 */
@Repository
public class LedgerInvariantRepository implements EntryOrigins {

    /** One currency of the ledger: its debits and credits, and how many entries have a line in it. */
    record CurrencyTotals(String currency, long debits, long credits, long entries) {}

    /** An account whose balance does not match what it should, with both sides on its normal side. */
    record AccountFigures(UUID accountId, long first, long second, long third) {}

    private final JdbcClient jdbc;

    public LedgerInvariantRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    List<UUID> organizations() {
        return jdbc.sql("SELECT DISTINCT organization_id FROM ledger.balances ORDER BY organization_id")
                .query(UUID.class)
                .list();
    }

    long entries(UUID organizationId) {
        return jdbc.sql("SELECT count(*) FROM ledger.entries WHERE organization_id = :organizationId")
                .param("organizationId", organizationId)
                .query(Long.class)
                .single();
    }

    /** Entries that do not balance in one of their currencies, in identifier order. */
    List<UUID> unbalancedEntries(UUID organizationId) {
        return jdbc.sql("""
                        SELECT DISTINCT entry_id FROM (
                            SELECT entry_id, currency, sum(CASE side WHEN 'debit' THEN amount ELSE -amount END) AS net
                            FROM ledger.entry_lines WHERE organization_id = :organizationId
                            GROUP BY entry_id, currency) per_currency
                        WHERE net <> 0 ORDER BY entry_id""")
                .param("organizationId", organizationId)
                .query(UUID.class)
                .list();
    }

    /** Entries whose lines are not the number they declare. */
    List<UUID> entriesWithoutTheirLines(UUID organizationId) {
        return jdbc.sql("""
                        SELECT e.id FROM ledger.entries e
                        LEFT JOIN (SELECT entry_id, count(*) AS lines FROM ledger.entry_lines
                                   WHERE organization_id = :organizationId GROUP BY entry_id) l ON l.entry_id = e.id
                        WHERE e.organization_id = :organizationId AND coalesce(l.lines, 0) <> e.line_count
                        ORDER BY e.id""")
                .param("organizationId", organizationId)
                .query(UUID.class)
                .list();
    }

    List<CurrencyTotals> currencyTotals(UUID organizationId) {
        return jdbc.sql("""
                        SELECT currency, coalesce(sum(amount) FILTER (WHERE side = 'debit'), 0) AS debits,
                               coalesce(sum(amount) FILTER (WHERE side = 'credit'), 0) AS credits,
                               count(DISTINCT entry_id) AS entries
                        FROM ledger.entry_lines WHERE organization_id = :organizationId
                        GROUP BY currency ORDER BY currency""")
                .param("organizationId", organizationId)
                .query((rs, row) -> new CurrencyTotals(
                        rs.getString("currency"), rs.getLong("debits"), rs.getLong("credits"), rs.getLong("entries")))
                .list();
    }

    long postingAccounts(UUID organizationId) {
        return jdbc.sql("SELECT count(*) FROM ledger.balances WHERE organization_id = :organizationId")
                .param("organizationId", organizationId)
                .query(Long.class)
                .single();
    }

    /**
     * Accounts whose materialized balance plus the deltas waiting to be folded is not the sum of their lines, on each
     * account's normal side: materialized, pending and lines.
     */
    List<AccountFigures> balancesNotMatchingLines(UUID organizationId) {
        return jdbc.sql("""
                        WITH lines AS (
                            SELECT account_id,
                                   coalesce(sum(amount) FILTER (WHERE side = 'debit'), 0) AS debits,
                                   coalesce(sum(amount) FILTER (WHERE side = 'credit'), 0) AS credits
                            FROM ledger.entry_lines WHERE organization_id = :organizationId GROUP BY account_id),
                        pending AS (
                            SELECT d.account_id,
                                   coalesce(sum(d.amount) FILTER (WHERE d.side = 'debit'), 0) AS debits,
                                   coalesce(sum(d.amount) FILTER (WHERE d.side = 'credit'), 0) AS credits
                            FROM ledger.balance_deltas d JOIN ledger.balances b ON b.account_id = d.account_id
                            WHERE b.organization_id = :organizationId GROUP BY d.account_id)
                        SELECT b.account_id,
                               CASE b.normal_side WHEN 'debit' THEN b.debits - b.credits ELSE b.credits - b.debits END
                                   AS materialized,
                               CASE b.normal_side WHEN 'debit' THEN coalesce(p.debits, 0) - coalesce(p.credits, 0)
                                   ELSE coalesce(p.credits, 0) - coalesce(p.debits, 0) END AS pending,
                               CASE b.normal_side WHEN 'debit' THEN coalesce(l.debits, 0) - coalesce(l.credits, 0)
                                   ELSE coalesce(l.credits, 0) - coalesce(l.debits, 0) END AS lines
                        FROM ledger.balances b
                        LEFT JOIN lines l ON l.account_id = b.account_id
                        LEFT JOIN pending p ON p.account_id = b.account_id
                        WHERE b.organization_id = :organizationId
                            AND (b.debits + coalesce(p.debits, 0) <> coalesce(l.debits, 0)
                                OR b.credits + coalesce(p.credits, 0) <> coalesce(l.credits, 0))
                        ORDER BY b.account_id""")
                .param("organizationId", organizationId)
                .query((rs, row) -> new AccountFigures(
                        rs.getObject("account_id", UUID.class),
                        rs.getLong("materialized"),
                        rs.getLong("pending"),
                        rs.getLong("lines")))
                .list();
    }

    /** What every account holds and its active holds add up to, over the organization: held, active holds, holds. */
    long[] heldTotals(UUID organizationId) {
        return jdbc.sql("""
                        SELECT (SELECT coalesce(sum(held), 0) FROM ledger.balances WHERE organization_id = :organizationId) AS held,
                               coalesce(sum(amount), 0) AS active, count(*) AS holds
                        FROM ledger.holds WHERE organization_id = :organizationId AND status = 'active'""")
                .param("organizationId", organizationId)
                .query((rs, row) -> new long[] {rs.getLong("held"), rs.getLong("active"), rs.getLong("holds")})
                .single();
    }

    /** Accounts whose held is not the sum of their active holds: held and active holds. */
    List<AccountFigures> heldNotMatchingHolds(UUID organizationId) {
        return jdbc.sql("""
                        SELECT b.account_id, b.held, coalesce(h.active, 0) AS active
                        FROM ledger.balances b
                        LEFT JOIN (SELECT account_id, sum(amount) AS active FROM ledger.holds
                                   WHERE organization_id = :organizationId AND status = 'active'
                                   GROUP BY account_id) h ON h.account_id = b.account_id
                        WHERE b.organization_id = :organizationId AND b.held <> coalesce(h.active, 0)
                        UNION ALL
                        SELECT h.account_id, 0, sum(h.amount)
                        FROM ledger.holds h
                        WHERE h.organization_id = :organizationId AND h.status = 'active'
                            AND NOT EXISTS (SELECT 1 FROM ledger.balances b WHERE b.account_id = h.account_id)
                        GROUP BY h.account_id
                        ORDER BY 1""")
                .param("organizationId", organizationId)
                .query((rs, row) -> new AccountFigures(rs.getObject(1, UUID.class), rs.getLong(2), rs.getLong(3), 0))
                .list();
    }

    /** Of the accounts that may not go negative: how many, and the lowest available balance (null when none). */
    Object[] constrained(UUID organizationId) {
        return jdbc.sql("""
                        SELECT count(*) AS accounts,
                               min(((CASE b.normal_side WHEN 'debit' THEN b.debits - b.credits ELSE b.credits - b.debits END)
                                   + coalesce(p.net, 0) - b.held)::bigint) AS lowest
                        FROM ledger.balances b
                        LEFT JOIN LATERAL (
                            SELECT sum(CASE WHEN d.side = b.normal_side THEN d.amount ELSE -d.amount END)::bigint AS net
                            FROM ledger.balance_deltas d WHERE d.account_id = b.account_id) p ON true
                        WHERE b.organization_id = :organizationId AND b.balance_constraint = 'non_negative'""")
                .param("organizationId", organizationId)
                .query((rs, row) -> new Object[] {rs.getLong("accounts"), rs.getObject("lowest", Long.class)})
                .single();
    }

    /** Accounts that may not go negative whose available balance is below zero: available. */
    List<AccountFigures> negativeAvailable(UUID organizationId) {
        return jdbc.sql("""
                        SELECT account_id, available FROM (
                            SELECT b.account_id,
                                   (CASE b.normal_side WHEN 'debit' THEN b.debits - b.credits ELSE b.credits - b.debits END)
                                       + coalesce(p.net, 0) - b.held AS available
                            FROM ledger.balances b
                            LEFT JOIN LATERAL (
                                SELECT sum(CASE WHEN d.side = b.normal_side THEN d.amount ELSE -d.amount END)::bigint AS net
                                FROM ledger.balance_deltas d WHERE d.account_id = b.account_id) p ON true
                            WHERE b.organization_id = :organizationId AND b.balance_constraint = 'non_negative') figures
                        WHERE available < 0 ORDER BY account_id""")
                .param("organizationId", organizationId)
                .query((rs, row) ->
                        new AccountFigures(rs.getObject("account_id", UUID.class), rs.getLong("available"), 0, 0))
                .list();
    }

    /** Every line of the organization's entries, as entryId:lineNumber, with the instant of its entry. */
    Map<String, Instant> lines(UUID organizationId) {
        Map<String, Instant> lines = new LinkedHashMap<>();
        jdbc.sql("""
                        SELECT l.entry_id, l.line_no, e.recorded_at FROM ledger.entry_lines l
                        JOIN ledger.entries e ON e.id = l.entry_id
                        WHERE l.organization_id = :organizationId""")
                .param("organizationId", organizationId)
                .query((rs, row) -> lines.put(
                        rs.getObject("entry_id", UUID.class) + ":" + rs.getInt("line_no"), instant(rs, "recorded_at")))
                .list();
        return lines;
    }

    /** Every hold of the organization: when it was placed, its status and when it was resolved. */
    List<Object[]> holds(UUID organizationId) {
        return jdbc.sql("""
                        SELECT id, created_at, status, resolved_at FROM ledger.holds WHERE organization_id = :organizationId""")
                .param("organizationId", organizationId)
                .query((rs, row) -> new Object[] {
                    rs.getObject("id", UUID.class),
                    instant(rs, "created_at"),
                    rs.getString("status"),
                    instant(rs, "resolved_at")
                })
                .list();
    }

    /** Every seal of the organization, by number, with the instant it was made. */
    Map<String, Instant> seals(UUID organizationId) {
        Map<String, Instant> seals = new LinkedHashMap<>();
        jdbc.sql("SELECT number, sealed_at FROM ledger.seals WHERE organization_id = :organizationId")
                .param("organizationId", organizationId)
                .query((rs, row) -> seals.put(Long.toString(rs.getLong("number")), instant(rs, "sealed_at")))
                .list();
        return seals;
    }

    @Override
    public List<OriginEntry> entriesFrom(UUID organizationId, Collection<String> originTypes) {
        return jdbc.sql("""
                        SELECT id, kind, origin_type, origin_id FROM ledger.entries
                        WHERE organization_id = :organizationId AND origin_type IN (:types)""")
                .param("organizationId", organizationId)
                .param("types", List.copyOf(originTypes))
                .query((rs, row) -> new OriginEntry(
                        rs.getObject("id", UUID.class),
                        rs.getString("kind"),
                        rs.getString("origin_type"),
                        rs.getObject("origin_id", UUID.class)))
                .list();
    }

    @Override
    public List<CaptureEntry> capturesOfHoldsFrom(UUID organizationId, Collection<String> holdOriginTypes) {
        return jdbc.sql("""
                        SELECT e.id, h.id AS hold_id, h.origin_type, h.origin_id
                        FROM ledger.entries e
                        JOIN ledger.holds h ON h.id = e.origin_id
                        WHERE e.organization_id = :organizationId AND e.kind = 'hold_capture' AND e.origin_type = 'hold'
                            AND h.origin_type IN (:types)""")
                .param("organizationId", organizationId)
                .param("types", List.copyOf(holdOriginTypes))
                .query((rs, row) -> new CaptureEntry(
                        rs.getObject("id", UUID.class),
                        rs.getObject("hold_id", UUID.class),
                        rs.getString("origin_type"),
                        rs.getObject("origin_id", UUID.class)))
                .list();
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
