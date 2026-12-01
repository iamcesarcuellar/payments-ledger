package com.iamcesarcuellar.ledger.reconciliation.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The differences reconciliation found, the ledger lines that formed them and their history, in explicit SQL. */
@Repository
public class DifferenceRepository {

    /** A difference of one element: its type, its amount (file minus ledger, as an effect on the position) and its state. */
    public record Difference(
            UUID id,
            UUID organizationId,
            String element,
            String type,
            long amount,
            String reference,
            UUID fileId,
            UUID lineFileId,
            Integer lineNo,
            String cause,
            UUID undoesId,
            Instant dueAt,
            Instant openedAt,
            String status,
            Instant closedAt,
            String closedHow,
            Long lateByMs) {

        public boolean isOpen() {
            return "open".equals(status);
        }
    }

    /** A change in a difference's history. */
    public record HistoryEvent(
            UUID id, UUID differenceId, String what, UUID actor, UUID resolutionId, String detail, Instant at) {}

    /** Filters of the list of differences. */
    public record Filter(String type, String status, UUID fileId) {}

    /** How many differences, and what they add up to. */
    public record Totals(long count, long amount) {}

    private static final String SELECT = """
            SELECT id, organization_id, element, type, amount,
                   coalesce(reference, (SELECT fl.reference FROM reconciliation.file_lines fl
                                        WHERE fl.file_id = line_file_id AND fl.line_no = reconciliation.differences.line_no))
                       AS reference,
                   file_id, line_file_id, line_no, cause, undoes_id, due_at, opened_at, status, closed_at, closed_how, late_by_ms
            FROM reconciliation.differences
            """;

    private static final RowMapper<Difference> MAPPER = (rs, row) -> difference(rs);

    private final JdbcClient jdbc;

    public DifferenceRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Difference> find(UUID organizationId, UUID id) {
        return jdbc.sql(SELECT + "WHERE organization_id = :organizationId AND id = :id")
                .param("organizationId", organizationId)
                .param("id", id)
                .query(MAPPER)
                .optional();
    }

    Optional<Difference> lock(UUID id) {
        return jdbc.sql(SELECT + "WHERE id = :id FOR UPDATE")
                .param("id", id)
                .query(MAPPER)
                .optional();
    }

    /** The element's open difference, locked. */
    Optional<Difference> lockOpen(UUID organizationId, String element) {
        return jdbc.sql(
                        SELECT
                                + "WHERE organization_id = :organizationId AND element = :element AND status = 'open' FOR UPDATE")
                .param("organizationId", organizationId)
                .param("element", element)
                .query(MAPPER)
                .optional();
    }

    /** The element's last difference closed by an approved adjustment: the one a late difference undoes. */
    Optional<Difference> lastAdjusted(UUID organizationId, String element) {
        return jdbc.sql(SELECT + """
                        WHERE organization_id = :organizationId AND element = :element AND closed_how = 'adjusted'
                        ORDER BY closed_at DESC, id DESC LIMIT 1""")
                .param("organizationId", organizationId)
                .param("element", element)
                .query(MAPPER)
                .optional();
    }

    /** The organization's differences, newest first, after the difference {@code before} when given. */
    public List<Difference> page(UUID organizationId, Filter filter, UUID before, int limit) {
        StringBuilder sql = new StringBuilder(SELECT).append("WHERE organization_id = :organizationId");
        if (filter.type() != null) {
            sql.append(" AND type = :type");
        }
        if (filter.status() != null) {
            sql.append(" AND status = :status");
        }
        if (filter.fileId() != null) {
            sql.append(" AND file_id = :fileId");
        }
        if (before != null) {
            sql.append(" AND id < :before");
        }
        sql.append(" ORDER BY id DESC LIMIT :limit");
        return jdbc.sql(sql.toString())
                .param("organizationId", organizationId)
                .param("type", filter.type(), Types.VARCHAR)
                .param("status", filter.status(), Types.VARCHAR)
                .param("fileId", filter.fileId(), Types.OTHER)
                .param("before", before, Types.OTHER)
                .param("limit", limit)
                .query(MAPPER)
                .list();
    }

    /** The open differences of the organization: how many and what they add up to. */
    public Totals open(UUID organizationId) {
        return jdbc.sql("""
                        SELECT count(*) AS count, coalesce(sum(amount), 0) AS amount FROM reconciliation.differences
                        WHERE organization_id = :organizationId AND status = 'open'""")
                .param("organizationId", organizationId)
                .query((rs, row) -> new Totals(rs.getLong("count"), rs.getLong("amount")))
                .single();
    }

    /** When the oldest open difference of all organizations was opened, if any is open. */
    Optional<Instant> oldestOpen() {
        return jdbc.sql("SELECT min(opened_at) FROM reconciliation.differences WHERE status = 'open'")
                .query((rs, row) -> ReconciliationSql.instant(rs, "min"))
                .optional()
                .flatMap(Optional::ofNullable);
    }

    void insert(Difference difference) {
        jdbc.sql("""
                        INSERT INTO reconciliation.differences (id, organization_id, element, type, amount, reference, file_id,
                            line_file_id, line_no, cause, undoes_id, due_at, opened_at, status)
                        VALUES (:id, :organizationId, :element, :type, :amount, :reference, :fileId, :lineFileId, :lineNo, :cause,
                            :undoes, :dueAt, :openedAt, 'open')""")
                .param("id", difference.id())
                .param("organizationId", difference.organizationId())
                .param("element", difference.element())
                .param("type", difference.type())
                .param("amount", difference.amount())
                .param("reference", difference.reference(), Types.VARCHAR)
                .param("fileId", difference.fileId())
                .param("lineFileId", difference.lineFileId(), Types.OTHER)
                .param("lineNo", difference.lineNo(), Types.INTEGER)
                .param("cause", difference.cause(), Types.VARCHAR)
                .param("undoes", difference.undoesId(), Types.OTHER)
                .param("dueAt", ReconciliationSql.timestamp(difference.dueAt()))
                .param("openedAt", ReconciliationSql.timestamp(difference.openedAt()))
                .update();
    }

    void insertLedgerLine(UUID differenceId, UUID entryId, int lineNo) {
        jdbc.sql("""
                        INSERT INTO reconciliation.difference_ledger_lines (difference_id, entry_id, line_no)
                        VALUES (:differenceId, :entryId, :lineNo)""")
                .param("differenceId", differenceId)
                .param("entryId", entryId)
                .param("lineNo", lineNo)
                .update();
    }

    /** A line of the ledger by its entry and number. */
    public record LineKey(UUID entryId, int lineNo) {}

    /** The keys of the ledger lines that formed the difference. */
    public List<LineKey> ledgerLineKeys(UUID differenceId) {
        return jdbc.sql("""
                        SELECT entry_id, line_no FROM reconciliation.difference_ledger_lines WHERE difference_id = :differenceId
                        ORDER BY entry_id, line_no""")
                .param("differenceId", differenceId)
                .query((rs, row) -> new LineKey(rs.getObject("entry_id", UUID.class), rs.getInt("line_no")))
                .list();
    }

    void close(UUID id, String how, Long lateByMs, Instant now) {
        jdbc.sql("""
                        UPDATE reconciliation.differences SET status = 'closed', closed_at = :now, closed_how = :how,
                            late_by_ms = :lateBy
                        WHERE id = :id AND status = 'open'""")
                .param("id", id)
                .param("how", how)
                .param("lateBy", lateByMs, Types.BIGINT)
                .param("now", ReconciliationSql.timestamp(now))
                .update();
    }

    void insertEvent(HistoryEvent event) {
        jdbc.sql("""
                        INSERT INTO reconciliation.difference_events (id, difference_id, what, actor, resolution_id, detail, at)
                        VALUES (:id, :differenceId, :what, :actor, :resolutionId, :detail, :at)""")
                .param("id", event.id())
                .param("differenceId", event.differenceId())
                .param("what", event.what())
                .param("actor", event.actor())
                .param("resolutionId", event.resolutionId(), Types.OTHER)
                .param("detail", event.detail(), Types.VARCHAR)
                .param("at", ReconciliationSql.timestamp(event.at()))
                .update();
    }

    public List<HistoryEvent> history(UUID differenceId) {
        return jdbc.sql("""
                        SELECT id, difference_id, what, actor, resolution_id, detail, at FROM reconciliation.difference_events
                        WHERE difference_id = :differenceId ORDER BY id""")
                .param("differenceId", differenceId)
                .query((rs, row) -> new HistoryEvent(
                        rs.getObject("id", UUID.class),
                        rs.getObject("difference_id", UUID.class),
                        rs.getString("what"),
                        rs.getObject("actor", UUID.class),
                        rs.getObject("resolution_id", UUID.class),
                        rs.getString("detail"),
                        ReconciliationSql.instant(rs, "at")))
                .list();
    }

    private static Difference difference(ResultSet rs) throws SQLException {
        return new Difference(
                rs.getObject("id", UUID.class),
                rs.getObject("organization_id", UUID.class),
                rs.getString("element"),
                rs.getString("type"),
                rs.getLong("amount"),
                rs.getString("reference"),
                rs.getObject("file_id", UUID.class),
                rs.getObject("line_file_id", UUID.class),
                ReconciliationSql.nullableInt(rs, "line_no"),
                rs.getString("cause"),
                rs.getObject("undoes_id", UUID.class),
                ReconciliationSql.instant(rs, "due_at"),
                ReconciliationSql.instant(rs, "opened_at"),
                rs.getString("status"),
                ReconciliationSql.instant(rs, "closed_at"),
                rs.getString("closed_how"),
                ReconciliationSql.nullableLong(rs, "late_by_ms"));
    }
}
