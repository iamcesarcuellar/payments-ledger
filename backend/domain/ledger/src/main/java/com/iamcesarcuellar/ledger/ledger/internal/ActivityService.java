package com.iamcesarcuellar.ledger.ledger.internal;

import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.ledger.AccountActivity;
import com.iamcesarcuellar.ledger.ledger.EntryKind;
import com.iamcesarcuellar.ledger.ledger.Origin;
import com.iamcesarcuellar.ledger.ledger.Side;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The ledger's side of {@link AccountActivity}, in explicit SQL over its own tables; nothing is locked. */
@Service
public class ActivityService implements AccountActivity {

    private final JdbcClient jdbc;

    public ActivityService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public Activity read(UUID organizationId, UUID accountId, Instant from, Instant to, String heldOrigin) {
        UUID fromId = Ids.lowestAt(from);
        UUID toId = to == null ? null : Ids.lowestAt(to);
        record Account(String normalSide, long debits, long credits, long pendingDebits, long pendingCredits) {}
        Account account = jdbc.sql("""
                        SELECT b.normal_side, b.debits, b.credits,
                               coalesce((SELECT sum(d.amount) FROM ledger.balance_deltas d
                                         WHERE d.account_id = b.account_id AND d.side = 'debit'), 0) AS pending_debits,
                               coalesce((SELECT sum(d.amount) FROM ledger.balance_deltas d
                                         WHERE d.account_id = b.account_id AND d.side = 'credit'), 0) AS pending_credits
                        FROM ledger.balances b
                        WHERE b.account_id = :accountId AND b.organization_id = :organizationId""")
                .param("accountId", accountId)
                .param("organizationId", organizationId)
                .query((rs, row) -> new Account(
                        rs.getString("normal_side"),
                        rs.getLong("debits"),
                        rs.getLong("credits"),
                        rs.getLong("pending_debits"),
                        rs.getLong("pending_credits")))
                .single();
        String normal = account.normalSide();
        long opening = jdbc.sql("""
                        SELECT coalesce(sum(CASE WHEN l.side = :normal THEN l.amount ELSE -l.amount END), 0)
                        FROM ledger.entry_lines l
                        WHERE l.account_id = :accountId AND l.organization_id = :organizationId AND l.entry_id < :fromId""")
                .param("normal", normal)
                .param("accountId", accountId)
                .param("organizationId", organizationId)
                .param("fromId", fromId)
                .query(Long.class)
                .single();
        List<ActivityLine> lines = jdbc.sql("""
                        SELECT l.entry_id, l.line_no, l.side, l.amount, e.kind, e.origin_type, e.origin_id, e.recorded_at,
                               h.origin_type AS hold_origin_type, h.origin_id AS hold_origin_id
                        FROM ledger.entry_lines l
                        JOIN ledger.entries e ON e.id = l.entry_id
                        LEFT JOIN ledger.holds h ON e.origin_type = 'hold' AND h.id = e.origin_id
                        WHERE l.account_id = :accountId AND l.organization_id = :organizationId AND l.entry_id >= :fromId
                            AND (CAST(:toId AS uuid) IS NULL OR l.entry_id < CAST(:toId AS uuid))
                        ORDER BY l.entry_id, l.line_no""")
                .param("accountId", accountId)
                .param("organizationId", organizationId)
                .param("fromId", fromId)
                .param("toId", toId, Types.OTHER)
                .query((rs, row) -> {
                    String originType = rs.getString("origin_type");
                    String holdOriginType = rs.getString("hold_origin_type");
                    OffsetDateTime recorded = rs.getObject("recorded_at", OffsetDateTime.class);
                    return new ActivityLine(
                            rs.getObject("entry_id", UUID.class),
                            rs.getInt("line_no"),
                            EntryKind.fromCode(rs.getString("kind")),
                            originType == null ? null : new Origin(originType, rs.getObject("origin_id", UUID.class)),
                            holdOriginType == null
                                    ? null
                                    : new Origin(holdOriginType, rs.getObject("hold_origin_id", UUID.class)),
                            Side.fromCode(rs.getString("side")),
                            rs.getLong("amount"),
                            recorded.toInstant());
                })
                .list();
        long closing = opening;
        for (ActivityLine line : lines) {
            closing += line.side().code().equals(normal) ? line.amount() : -line.amount();
        }
        Long ledger = null;
        if (to == null) {
            long debits = account.debits() + account.pendingDebits();
            long credits = account.credits() + account.pendingCredits();
            ledger = "debit".equals(normal) ? debits - credits : credits - debits;
        }
        record Held(long amount, int holds) {}
        Held held = heldOrigin == null
                ? new Held(0, 0)
                : jdbc.sql("""
                        SELECT coalesce(sum(h.amount), 0) AS amount, count(*) AS holds
                        FROM ledger.holds h
                        WHERE h.account_id = :accountId AND h.organization_id = :organizationId AND h.origin_type = :origin
                            AND (CAST(:to AS timestamptz) IS NULL AND h.status = 'active'
                                 OR CAST(:to AS timestamptz) IS NOT NULL AND h.created_at < CAST(:to AS timestamptz)
                                    AND (h.resolved_at IS NULL OR h.resolved_at >= CAST(:to AS timestamptz)))""")
                        .param("accountId", accountId)
                        .param("organizationId", organizationId)
                        .param("origin", heldOrigin)
                        .param("to", to == null ? null : to.atOffset(ZoneOffset.UTC), Types.TIMESTAMP_WITH_TIMEZONE)
                        .query((rs, row) -> new Held(rs.getLong("amount"), rs.getInt("holds")))
                        .single();
        return new Activity(normal, opening, closing, ledger, lines, held.amount(), held.holds());
    }
}
