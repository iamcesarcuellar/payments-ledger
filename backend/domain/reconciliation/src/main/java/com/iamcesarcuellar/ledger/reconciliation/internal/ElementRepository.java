package com.iamcesarcuellar.ledger.reconciliation.internal;

import com.iamcesarcuellar.ledger.reconciliation.internal.LedgerLineRepository.LedgerLine;
import com.iamcesarcuellar.ledger.reconciliation.internal.SettlementFileRepository.FileLine;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The elements of reconciliation, in explicit SQL (ADR 92): the lines of files and of the ledger attached to each, once,
 * and what an element adds up to on each side and in its approved adjustments.
 */
@Repository
public class ElementRepository {

    /**
     * What an element adds up to: the effect of its lines of files on the position (and how many), of its lines of the
     * ledger (and how many), and of the adjustments approved for its differences.
     */
    public record State(long fileEffect, int fileLines, long ledgerEffect, int ledgerLines, long adjusted) {

        /** What the file says minus what the ledger says, its adjustments counted. */
        public long residual() {
            return fileEffect - ledgerEffect - adjusted;
        }
    }

    private final JdbcClient jdbc;

    public ElementRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** The element of a line of a file that is the first with its reference and direction. */
    static String ofReference(String direction, String reference) {
        return "ref:" + direction + ":" + reference;
    }

    /** The element of a line of a file that repeats an earlier one: the line itself. */
    static String ofDuplicate(UUID fileId, int lineNo) {
        return "dup:" + fileId + ":" + lineNo;
    }

    /**
     * The element of a line of the ledger: the rail's operation it comes from, by its reference and the direction the file
     * gives it (a debit of the clearing account is a credit of the file), or, without a reference, the line itself,
     * which its reversal joins.
     */
    static String ofLedgerLine(LedgerLine line) {
        if (line.reference() != null) {
            return ofReference("debit".equals(line.side()) ? "credit" : "debit", line.reference());
        }
        UUID entry = "reversal".equals(line.entryKind()) && line.reverses() != null ? line.reverses() : line.entryId();
        return "line:" + entry + ":" + line.lineNo();
    }

    /** The rail's reference of an element, when it has one. */
    static String referenceOf(String element) {
        return element.startsWith("ref:") ? element.substring(element.indexOf(':', 4) + 1) : null;
    }

    boolean hasPrimary(UUID organizationId, String element) {
        return jdbc.sql("""
                        SELECT EXISTS (SELECT 1 FROM reconciliation.element_file_lines
                                       WHERE organization_id = :organizationId AND element = :element AND role = 'primary')""")
                .param("organizationId", organizationId)
                .param("element", element)
                .query(Boolean.class)
                .single();
    }

    /** Whether anything belongs to the element yet: a line of a file or of the ledger. */
    boolean isDue(UUID organizationId, String element) {
        return jdbc.sql("""
                        SELECT EXISTS (SELECT 1 FROM reconciliation.element_file_lines
                                       WHERE organization_id = :organizationId AND element = :element)
                            OR EXISTS (SELECT 1 FROM reconciliation.element_lines
                                       WHERE organization_id = :organizationId AND element = :element)""")
                .param("organizationId", organizationId)
                .param("element", element)
                .query(Boolean.class)
                .single();
    }

    void attachFileLine(UUID organizationId, FileLine line, String element, boolean primary, Instant now) {
        jdbc.sql("""
                        INSERT INTO reconciliation.element_file_lines (file_id, line_no, organization_id, element, role, attached_at)
                        VALUES (:fileId, :lineNo, :organizationId, :element, :role, :now)""")
                .param("fileId", line.fileId())
                .param("lineNo", line.lineNo())
                .param("organizationId", organizationId)
                .param("element", element)
                .param("role", primary ? "primary" : "duplicate")
                .param("now", ReconciliationSql.timestamp(now))
                .update();
    }

    void attachLedgerLine(LedgerLine line, String element, Instant now) {
        jdbc.sql("""
                        INSERT INTO reconciliation.element_lines (entry_id, line_no, organization_id, element, attached_at)
                        VALUES (:entryId, :lineNo, :organizationId, :element, :now)""")
                .param("entryId", line.entryId())
                .param("lineNo", line.lineNo())
                .param("organizationId", line.organizationId())
                .param("element", element)
                .param("now", ReconciliationSql.timestamp(now))
                .update();
    }

    State state(UUID organizationId, String element) {
        return jdbc.sql("""
                        SELECT f.effect AS file_effect, f.lines AS file_lines, l.effect AS ledger_effect, l.lines AS ledger_lines,
                               a.effect AS adjusted
                        FROM (SELECT coalesce(sum(CASE fl.direction WHEN 'credit' THEN fl.amount ELSE -fl.amount END), 0) AS effect,
                                     count(*) AS lines
                              FROM reconciliation.element_file_lines e
                              JOIN reconciliation.file_lines fl ON fl.file_id = e.file_id AND fl.line_no = e.line_no
                              WHERE e.organization_id = :organizationId AND e.element = :element) f,
                             (SELECT coalesce(sum(CASE ll.side WHEN 'debit' THEN ll.amount ELSE -ll.amount END), 0) AS effect,
                                     count(*) AS lines
                              FROM reconciliation.element_lines e
                              JOIN reconciliation.ledger_lines ll ON ll.entry_id = e.entry_id AND ll.line_no = e.line_no
                              WHERE e.organization_id = :organizationId AND e.element = :element) l,
                             (SELECT coalesce(sum(r.effect), 0) AS effect
                              FROM reconciliation.differences d
                              JOIN reconciliation.resolutions r ON r.difference_id = d.id AND r.status = 'approved'
                              WHERE d.organization_id = :organizationId AND d.element = :element) a""")
                .param("organizationId", organizationId)
                .param("element", element)
                .query((rs, row) -> new State(
                        rs.getLong("file_effect"),
                        rs.getInt("file_lines"),
                        rs.getLong("ledger_effect"),
                        rs.getInt("ledger_lines"),
                        rs.getLong("adjusted")))
                .single();
    }

    /** The element's line of a file: its first one, or the duplicate that is the element. */
    Optional<FileLine> fileLineOf(UUID organizationId, String element) {
        return jdbc.sql("""
                        SELECT fl.file_id, fl.line_no, fl.direction, fl.amount, fl.kind, fl.reference, fl.end_to_end_id,
                               fl.original_transaction_id, fl.settlement_date, fl.booked_at
                        FROM reconciliation.element_file_lines e
                        JOIN reconciliation.file_lines fl ON fl.file_id = e.file_id AND fl.line_no = e.line_no
                        WHERE e.organization_id = :organizationId AND e.element = :element
                        ORDER BY e.attached_at, fl.file_id, fl.line_no LIMIT 1""")
                .param("organizationId", organizationId)
                .param("element", element)
                .query((rs, row) -> new FileLine(
                        rs.getObject("file_id", UUID.class),
                        rs.getInt("line_no"),
                        rs.getString("direction"),
                        rs.getLong("amount"),
                        rs.getString("kind"),
                        rs.getString("reference"),
                        rs.getString("end_to_end_id"),
                        rs.getString("original_transaction_id"),
                        rs.getObject("settlement_date", java.time.LocalDate.class),
                        ReconciliationSql.instant(rs, "booked_at")))
                .optional();
    }

    /** The element's lines of the ledger, in the order they were recorded. */
    List<LedgerLine> ledgerLinesOf(UUID organizationId, String element) {
        return jdbc.sql("""
                        SELECT l.entry_id, l.line_no, l.organization_id, l.account_id, l.side, l.amount, l.recorded_at,
                               l.entry_kind, l.origin_type, l.origin_id, l.reverses_entry_id, l.reference
                        FROM reconciliation.element_lines e
                        JOIN reconciliation.ledger_lines l ON l.entry_id = e.entry_id AND l.line_no = e.line_no
                        WHERE e.organization_id = :organizationId AND e.element = :element
                        ORDER BY l.recorded_at, l.entry_id, l.line_no""")
                .param("organizationId", organizationId)
                .param("element", element)
                .query(LedgerLineRepository.MAPPER)
                .list();
    }

    /** How many of the file's first lines have lines of the ledger whose element says the same on both sides. */
    int matchedLines(UUID organizationId, UUID fileId) {
        return jdbc.sql("""
                        SELECT count(*) FROM reconciliation.element_file_lines e
                        WHERE e.file_id = :fileId AND e.role = 'primary'
                          AND EXISTS (SELECT 1 FROM reconciliation.element_lines x
                                      WHERE x.organization_id = :organizationId AND x.element = e.element)
                          AND NOT EXISTS (SELECT 1 FROM reconciliation.differences d
                                          WHERE d.organization_id = :organizationId AND d.element = e.element
                                            AND d.status = 'open')""")
                .param("organizationId", organizationId)
                .param("fileId", fileId)
                .query(Integer.class)
                .single();
    }

    /** The element each line of a file belongs to, and whether it is its first line or a duplicate. */
    record Attachment(int lineNo, String element, String role) {}

    List<Attachment> attachmentsOf(UUID fileId) {
        return jdbc.sql(
                        "SELECT line_no, element, role FROM reconciliation.element_file_lines WHERE file_id = :fileId ORDER BY line_no")
                .param("fileId", fileId)
                .query((rs, row) -> new Attachment(rs.getInt("line_no"), rs.getString("element"), rs.getString("role")))
                .list();
    }

    /** The elements the given ledger lines belong to, by entry and line. */
    java.util.Map<String, String> elementsOfLines(UUID organizationId, List<LedgerLine> lines) {
        java.util.Map<String, String> found = new java.util.HashMap<>();
        if (lines.isEmpty()) {
            return found;
        }
        jdbc.sql("""
                        SELECT entry_id, line_no, element FROM reconciliation.element_lines
                        WHERE organization_id = :organizationId AND entry_id IN (:entries)""")
                .param("organizationId", organizationId)
                .param(
                        "entries",
                        lines.stream().map(LedgerLine::entryId).distinct().toList())
                .query((org.springframework.jdbc.core.RowCallbackHandler) rs -> found.put(
                        rs.getObject("entry_id", UUID.class) + ":" + rs.getInt("line_no"), rs.getString("element")));
        return found;
    }
}
