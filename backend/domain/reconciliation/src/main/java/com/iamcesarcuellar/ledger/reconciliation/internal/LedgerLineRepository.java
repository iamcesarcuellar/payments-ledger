package com.iamcesarcuellar.ledger.reconciliation.internal;

import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The ledger's side of reconciliation, in explicit SQL: each line of a rail clearing account as the consumer read it from
 * the movements topic, written once (ADR 91), and what reconciliation asks of them.
 */
@Repository
public class LedgerLineRepository {

    /** The kind of the entries that settle differences: their lines belong to their difference, never to an element. */
    static final String ADJUSTMENT = "reconciliation_adjustment";

    /** A line of the clearing account. */
    public record LedgerLine(
            UUID entryId,
            int lineNo,
            UUID organizationId,
            UUID accountId,
            String side,
            long amount,
            Instant recordedAt,
            String entryKind,
            String originType,
            UUID originId,
            UUID reverses,
            String reference) {

        /** The line's effect on the organization's position at the rail: the clearing account is an asset. */
        public long effect() {
            return "debit".equals(side) ? amount : -amount;
        }
    }

    /** What the copy holds of an account before an instant, debits and credits. */
    public record Sums(long debits, long credits) {}

    private static final String SELECT = """
            SELECT entry_id, line_no, organization_id, account_id, side, amount, recorded_at, entry_kind, origin_type, origin_id,
                   reverses_entry_id, reference
            FROM reconciliation.ledger_lines l
            """;

    static final RowMapper<LedgerLine> MAPPER = (rs, row) -> new LedgerLine(
            rs.getObject("entry_id", UUID.class),
            rs.getInt("line_no"),
            rs.getObject("organization_id", UUID.class),
            rs.getObject("account_id", UUID.class),
            rs.getString("side"),
            rs.getLong("amount"),
            ReconciliationSql.instant(rs, "recorded_at"),
            rs.getString("entry_kind"),
            rs.getString("origin_type"),
            rs.getObject("origin_id", UUID.class),
            rs.getObject("reverses_entry_id", UUID.class),
            rs.getString("reference"));

    private final JdbcClient jdbc;

    public LedgerLineRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Writes the line unless it is there already; true when it was written. */
    boolean insert(LedgerLine line, UUID eventId, Instant now) {
        return jdbc.sql("""
                        INSERT INTO reconciliation.ledger_lines (entry_id, line_no, organization_id, account_id, side, amount,
                            recorded_at, entry_kind, origin_type, origin_id, reverses_entry_id, reference, event_id, stored_at)
                        VALUES (:entryId, :lineNo, :organizationId, :accountId, :side, :amount, :recordedAt, :kind, :originType,
                            :originId, :reverses, :reference, :eventId, :now)
                        ON CONFLICT (entry_id, line_no) DO NOTHING""")
                        .param("entryId", line.entryId())
                        .param("lineNo", line.lineNo())
                        .param("organizationId", line.organizationId())
                        .param("accountId", line.accountId())
                        .param("side", line.side())
                        .param("amount", line.amount())
                        .param("recordedAt", ReconciliationSql.timestamp(line.recordedAt()))
                        .param("kind", line.entryKind())
                        .param("originType", line.originType(), Types.VARCHAR)
                        .param("originId", line.originId(), Types.OTHER)
                        .param("reverses", line.reverses(), Types.OTHER)
                        .param("reference", line.reference(), Types.VARCHAR)
                        .param("eventId", eventId)
                        .param("now", ReconciliationSql.timestamp(now))
                        .update()
                == 1;
    }

    /** The debits and credits the copy holds of the account in entries recorded before the instant. */
    Sums sumsBefore(UUID organizationId, UUID accountId, Instant before) {
        return jdbc.sql("""
                        SELECT coalesce(sum(amount) FILTER (WHERE side = 'debit'), 0) AS debits,
                               coalesce(sum(amount) FILTER (WHERE side = 'credit'), 0) AS credits
                        FROM reconciliation.ledger_lines
                        WHERE organization_id = :organizationId AND account_id = :accountId AND recorded_at < :before""")
                .param("organizationId", organizationId)
                .param("accountId", accountId)
                .param("before", ReconciliationSql.timestamp(before))
                .query((rs, row) -> new Sums(rs.getLong("debits"), rs.getLong("credits")))
                .single();
    }

    /**
     * The lines that belong to no element yet and are no adjustment, recorded before {@code before}, in the order they
     * were recorded: what is in transit, or what a reconciliation is about to explain.
     */
    List<LedgerLine> unattached(UUID organizationId, Instant before) {
        return jdbc.sql(SELECT + """
                        WHERE l.organization_id = :organizationId AND l.recorded_at < :before AND l.entry_kind <> :adjustment
                          AND NOT EXISTS (SELECT 1 FROM reconciliation.element_lines e
                                          WHERE e.entry_id = l.entry_id AND e.line_no = l.line_no)
                        ORDER BY l.recorded_at, l.entry_id, l.line_no""")
                .param("organizationId", organizationId)
                .param("before", ReconciliationSql.timestamp(before))
                .param("adjustment", ADJUSTMENT)
                .query(MAPPER)
                .list();
    }

    /** The effect on the position of the lines attached to elements that were recorded at or after the instant. */
    long attachedFrom(UUID organizationId, Instant from) {
        return jdbc.sql("""
                        SELECT coalesce(sum(CASE l.side WHEN 'debit' THEN l.amount ELSE -l.amount END), 0)
                        FROM reconciliation.element_lines e
                        JOIN reconciliation.ledger_lines l ON l.entry_id = e.entry_id AND l.line_no = e.line_no
                        WHERE e.organization_id = :organizationId AND l.recorded_at >= :from""")
                .param("organizationId", organizationId)
                .param("from", ReconciliationSql.timestamp(from))
                .query(Long.class)
                .single();
    }

    public List<LedgerLine> byKeys(List<UUID> entries, List<Integer> lines) {
        if (entries.isEmpty()) {
            return List.of();
        }
        StringBuilder sql = new StringBuilder(SELECT).append("WHERE (l.entry_id, l.line_no) IN (");
        java.util.Map<String, Object> params = new java.util.HashMap<>();
        for (int index = 0; index < entries.size(); index++) {
            sql.append(index == 0 ? "" : ", ")
                    .append("(:e")
                    .append(index)
                    .append(", CAST(:n")
                    .append(index)
                    .append(" AS smallint))");
            params.put("e" + index, entries.get(index));
            params.put("n" + index, lines.get(index));
        }
        sql.append(") ORDER BY l.recorded_at, l.entry_id, l.line_no");
        return jdbc.sql(sql.toString()).params(params).query(MAPPER).list();
    }
}
