package com.iamcesarcuellar.ledger.reconciliation.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The settlement files taken from the rail, what each entry of the mailbox was, and the files' lines, in explicit SQL. */
@Repository
public class SettlementFileRepository {

    public static final String WAITING_PREVIOUS = "waiting_previous";
    public static final String VALIDATED = "validated";
    public static final String REJECTED = "rejected";
    public static final String RECONCILED = "reconciled";

    /** A file as it was kept, where it stands, and the photo of its reconciliation. */
    public record SettlementFile(
            UUID id,
            UUID organizationId,
            String railFileId,
            String messageId,
            Integer sequence,
            LocalDate settlementDate,
            Instant periodFrom,
            Instant periodTo,
            String currency,
            Long openingBalance,
            Long closingBalance,
            Integer lineCount,
            Integer creditCount,
            Long creditSum,
            Integer debitCount,
            Long debitSum,
            byte[] sha256,
            int size,
            Instant receivedAt,
            String status,
            String rejectionReason,
            Instant validatedAt,
            Instant reconciledAt,
            Long ledgerBalance,
            Long inTransit,
            Long openAmount,
            Long unexplained,
            Integer matchedLines,
            String differences) {}

    /** A line of a file. */
    public record FileLine(
            UUID fileId,
            int lineNo,
            String direction,
            long amount,
            String kind,
            String reference,
            String endToEndId,
            String originalTransactionId,
            LocalDate settlementDate,
            Instant bookedAt) {

        /** The line's effect on the organization's position at the rail: a credit adds, a debit takes away. */
        public long effect() {
            return "credit".equals(direction) ? amount : -amount;
        }
    }

    /** What an entry of the mailbox was. */
    public record Receipt(
            UUID id,
            UUID organizationId,
            long mailboxSequence,
            String railFileId,
            String messageId,
            byte[] sha256,
            String outcome,
            UUID fileId,
            String detail,
            Instant receivedAt) {}

    /** The photo a reconciliation leaves on its file (ADR 96). */
    public record Photo(
            long ledgerBalance,
            long inTransit,
            long openAmount,
            long unexplained,
            int matchedLines,
            String differences) {}

    private static final String SELECT = """
            SELECT id, organization_id, rail_file_id, message_id, sequence, settlement_date, period_from, period_to, currency,
                   opening_balance, closing_balance, line_count, credit_count, credit_sum, debit_count, debit_sum, sha256,
                   octet_length(content) AS size, received_at, status, rejection_reason, validated_at, reconciled_at,
                   ledger_balance, in_transit, open_amount, unexplained, matched_lines, differences::text AS differences
            FROM reconciliation.files
            """;

    private static final RowMapper<SettlementFile> MAPPER = (rs, row) -> file(rs);

    private static final RowMapper<FileLine> LINE_MAPPER = (rs, row) -> new FileLine(
            rs.getObject("file_id", UUID.class),
            rs.getInt("line_no"),
            rs.getString("direction"),
            rs.getLong("amount"),
            rs.getString("kind"),
            rs.getString("reference"),
            rs.getString("end_to_end_id"),
            rs.getString("original_transaction_id"),
            rs.getObject("settlement_date", LocalDate.class),
            ReconciliationSql.instant(rs, "booked_at"));

    private final JdbcClient jdbc;

    public SettlementFileRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<SettlementFile> find(UUID organizationId, UUID id) {
        return jdbc.sql(SELECT + "WHERE organization_id = :organizationId AND id = :id")
                .param("organizationId", organizationId)
                .param("id", id)
                .query(MAPPER)
                .optional();
    }

    Optional<SettlementFile> lock(UUID id) {
        return jdbc.sql(SELECT + "WHERE id = :id FOR UPDATE")
                .param("id", id)
                .query(MAPPER)
                .optional();
    }

    Optional<SettlementFile> byMessage(UUID organizationId, String messageId) {
        return jdbc.sql(SELECT + "WHERE organization_id = :organizationId AND message_id = :messageId")
                .param("organizationId", organizationId)
                .param("messageId", messageId)
                .query(MAPPER)
                .optional();
    }

    /** The file of that number that was not rejected, if any. */
    Optional<SettlementFile> bySequence(UUID organizationId, int sequence) {
        return jdbc.sql(SELECT
                        + "WHERE organization_id = :organizationId AND sequence = :sequence AND status <> 'rejected'")
                .param("organizationId", organizationId)
                .param("sequence", sequence)
                .query(MAPPER)
                .optional();
    }

    public Optional<byte[]> content(UUID organizationId, UUID id) {
        return jdbc.sql("SELECT content FROM reconciliation.files WHERE organization_id = :organizationId AND id = :id")
                .param("organizationId", organizationId)
                .param("id", id)
                .query(byte[].class)
                .optional();
    }

    /** The organization's files, newest first, after the file {@code before} when given, of one status when given. */
    public List<SettlementFile> page(UUID organizationId, String status, UUID before, int limit) {
        StringBuilder sql = new StringBuilder(SELECT).append("WHERE organization_id = :organizationId");
        if (status != null) {
            sql.append(" AND status = :status");
        }
        if (before != null) {
            sql.append(" AND id < :before");
        }
        sql.append(" ORDER BY id DESC LIMIT :limit");
        return jdbc.sql(sql.toString())
                .param("organizationId", organizationId)
                .param("status", status, Types.VARCHAR)
                .param("before", before, Types.OTHER)
                .param("limit", limit)
                .query(MAPPER)
                .list();
    }

    /** The last file reconciled, the one whose cut the proof of balance stands on. */
    public Optional<SettlementFile> lastReconciled(UUID organizationId) {
        return jdbc.sql(
                        SELECT
                                + "WHERE organization_id = :organizationId AND status = 'reconciled' ORDER BY sequence DESC LIMIT 1")
                .param("organizationId", organizationId)
                .query(MAPPER)
                .optional();
    }

    /** The validated file of the lowest number: the next one to reconcile, once the one before it is reconciled. */
    Optional<SettlementFile> nextValidated(UUID organizationId) {
        return jdbc.sql(SELECT
                        + "WHERE organization_id = :organizationId AND status = 'validated' ORDER BY sequence LIMIT 1")
                .param("organizationId", organizationId)
                .query(MAPPER)
                .optional();
    }

    /** The files that wait for the one before them, lowest number first. */
    List<SettlementFile> waitingPrevious(UUID organizationId) {
        return jdbc.sql(SELECT
                        + "WHERE organization_id = :organizationId AND status = 'waiting_previous' ORDER BY sequence")
                .param("organizationId", organizationId)
                .query(MAPPER)
                .list();
    }

    /** How many files wait, validated or for the one before, across organizations. */
    long waitingCount() {
        return jdbc.sql("SELECT count(*) FROM reconciliation.files WHERE status IN ('waiting_previous', 'validated')")
                .query(Long.class)
                .single();
    }

    void insert(SettlementFile file, byte[] content) {
        jdbc.sql("""
                        INSERT INTO reconciliation.files (id, organization_id, rail_file_id, message_id, sequence, settlement_date,
                            period_from, period_to, currency, opening_balance, closing_balance, line_count, credit_count,
                            credit_sum, debit_count, debit_sum, sha256, content, received_at, status, rejection_reason,
                            validated_at)
                        VALUES (:id, :organizationId, :railFileId, :messageId, :sequence, :date, :from, :to, :currency, :opening,
                            :closing, :lineCount, :creditCount, :creditSum, :debitCount, :debitSum, :sha256, :content,
                            :receivedAt, :status, :reason, :validatedAt)""")
                .param("id", file.id())
                .param("organizationId", file.organizationId())
                .param("railFileId", file.railFileId())
                .param("messageId", file.messageId())
                .param("sequence", file.sequence(), Types.INTEGER)
                .param("date", file.settlementDate(), Types.DATE)
                .param("from", ReconciliationSql.timestamp(file.periodFrom()), Types.TIMESTAMP_WITH_TIMEZONE)
                .param("to", ReconciliationSql.timestamp(file.periodTo()), Types.TIMESTAMP_WITH_TIMEZONE)
                .param("currency", file.currency(), Types.VARCHAR)
                .param("opening", file.openingBalance(), Types.BIGINT)
                .param("closing", file.closingBalance(), Types.BIGINT)
                .param("lineCount", file.lineCount(), Types.INTEGER)
                .param("creditCount", file.creditCount(), Types.INTEGER)
                .param("creditSum", file.creditSum(), Types.BIGINT)
                .param("debitCount", file.debitCount(), Types.INTEGER)
                .param("debitSum", file.debitSum(), Types.BIGINT)
                .param("sha256", file.sha256())
                .param("content", content)
                .param("receivedAt", ReconciliationSql.timestamp(file.receivedAt()))
                .param("status", file.status())
                .param("reason", file.rejectionReason(), Types.VARCHAR)
                .param("validatedAt", ReconciliationSql.timestamp(file.validatedAt()), Types.TIMESTAMP_WITH_TIMEZONE)
                .update();
    }

    void insertLine(UUID organizationId, FileLine line) {
        jdbc.sql("""
                        INSERT INTO reconciliation.file_lines (file_id, line_no, organization_id, direction, amount, kind,
                            reference, end_to_end_id, original_transaction_id, settlement_date, booked_at)
                        VALUES (:fileId, :lineNo, :organizationId, :direction, :amount, :kind, :reference, :endToEnd, :original,
                            :date, :bookedAt)""")
                .param("fileId", line.fileId())
                .param("lineNo", line.lineNo())
                .param("organizationId", organizationId)
                .param("direction", line.direction())
                .param("amount", line.amount())
                .param("kind", line.kind())
                .param("reference", line.reference())
                .param("endToEnd", line.endToEndId(), Types.VARCHAR)
                .param("original", line.originalTransactionId(), Types.VARCHAR)
                .param("date", line.settlementDate())
                .param("bookedAt", ReconciliationSql.timestamp(line.bookedAt()))
                .update();
    }

    public List<FileLine> lines(UUID fileId) {
        return jdbc.sql("""
                        SELECT file_id, line_no, direction, amount, kind, reference, end_to_end_id, original_transaction_id,
                               settlement_date, booked_at
                        FROM reconciliation.file_lines WHERE file_id = :fileId ORDER BY line_no""").param("fileId", fileId).query(LINE_MAPPER).list();
    }

    public Optional<FileLine> line(UUID fileId, int lineNo) {
        return jdbc.sql("""
                        SELECT file_id, line_no, direction, amount, kind, reference, end_to_end_id, original_transaction_id,
                               settlement_date, booked_at
                        FROM reconciliation.file_lines WHERE file_id = :fileId AND line_no = :lineNo""")
                .param("fileId", fileId)
                .param("lineNo", lineNo)
                .query(LINE_MAPPER)
                .optional();
    }

    void validated(UUID id, Instant now) {
        jdbc.sql("UPDATE reconciliation.files SET status = 'validated', validated_at = :now WHERE id = :id")
                .param("id", id)
                .param("now", ReconciliationSql.timestamp(now))
                .update();
    }

    void rejected(UUID id, String reason) {
        jdbc.sql("UPDATE reconciliation.files SET status = 'rejected', rejection_reason = :reason WHERE id = :id")
                .param("id", id)
                .param("reason", reason)
                .update();
    }

    void reconciled(UUID id, Instant now, Photo photo) {
        jdbc.sql("""
                        UPDATE reconciliation.files SET status = 'reconciled', reconciled_at = :now, ledger_balance = :balance,
                            in_transit = :transit, open_amount = :open, unexplained = :unexplained, matched_lines = :matched,
                            differences = CAST(:differences AS jsonb)
                        WHERE id = :id""")
                .param("id", id)
                .param("now", ReconciliationSql.timestamp(now))
                .param("balance", photo.ledgerBalance())
                .param("transit", photo.inTransit())
                .param("open", photo.openAmount())
                .param("unexplained", photo.unexplained())
                .param("matched", photo.matchedLines())
                .param("differences", photo.differences())
                .update();
    }

    void insertReceipt(Receipt receipt) {
        jdbc.sql("""
                        INSERT INTO reconciliation.receipts (id, organization_id, mailbox_sequence, rail_file_id, message_id,
                            sha256, outcome, file_id, detail, received_at)
                        VALUES (:id, :organizationId, :sequence, :railFileId, :messageId, :sha256, :outcome, :fileId, :detail,
                            :receivedAt)""")
                .param("id", receipt.id())
                .param("organizationId", receipt.organizationId())
                .param("sequence", receipt.mailboxSequence())
                .param("railFileId", receipt.railFileId())
                .param("messageId", receipt.messageId())
                .param("sha256", receipt.sha256())
                .param("outcome", receipt.outcome())
                .param("fileId", receipt.fileId(), Types.OTHER)
                .param("detail", receipt.detail(), Types.VARCHAR)
                .param("receivedAt", ReconciliationSql.timestamp(receipt.receivedAt()))
                .update();
    }

    /** What each entry of the mailbox that carried this file was, oldest first. */
    public List<Receipt> receiptsOf(UUID fileId) {
        return jdbc.sql("""
                        SELECT id, organization_id, mailbox_sequence, rail_file_id, message_id, sha256, outcome, file_id, detail,
                               received_at
                        FROM reconciliation.receipts WHERE file_id = :fileId ORDER BY mailbox_sequence""")
                .param("fileId", fileId)
                .query((rs, row) -> new Receipt(
                        rs.getObject("id", UUID.class),
                        rs.getObject("organization_id", UUID.class),
                        rs.getLong("mailbox_sequence"),
                        rs.getString("rail_file_id"),
                        rs.getString("message_id"),
                        rs.getBytes("sha256"),
                        rs.getString("outcome"),
                        rs.getObject("file_id", UUID.class),
                        rs.getString("detail"),
                        ReconciliationSql.instant(rs, "received_at")))
                .list();
    }

    /** The organization's conflicts: entries of the mailbox with a message or a number already taken, and other content. */
    public List<Receipt> conflicts(UUID organizationId, int limit) {
        return jdbc.sql("""
                        SELECT id, organization_id, mailbox_sequence, rail_file_id, message_id, sha256, outcome, file_id, detail,
                               received_at
                        FROM reconciliation.receipts WHERE organization_id = :organizationId AND outcome = 'conflict'
                        ORDER BY mailbox_sequence DESC LIMIT :limit""")
                .param("organizationId", organizationId)
                .param("limit", limit)
                .query((rs, row) -> new Receipt(
                        rs.getObject("id", UUID.class),
                        rs.getObject("organization_id", UUID.class),
                        rs.getLong("mailbox_sequence"),
                        rs.getString("rail_file_id"),
                        rs.getString("message_id"),
                        rs.getBytes("sha256"),
                        rs.getString("outcome"),
                        rs.getObject("file_id", UUID.class),
                        rs.getString("detail"),
                        ReconciliationSql.instant(rs, "received_at")))
                .list();
    }

    private static SettlementFile file(ResultSet rs) throws SQLException {
        return new SettlementFile(
                rs.getObject("id", UUID.class),
                rs.getObject("organization_id", UUID.class),
                rs.getString("rail_file_id"),
                rs.getString("message_id"),
                ReconciliationSql.nullableInt(rs, "sequence"),
                rs.getObject("settlement_date", LocalDate.class),
                ReconciliationSql.instant(rs, "period_from"),
                ReconciliationSql.instant(rs, "period_to"),
                rs.getString("currency"),
                ReconciliationSql.nullableLong(rs, "opening_balance"),
                ReconciliationSql.nullableLong(rs, "closing_balance"),
                ReconciliationSql.nullableInt(rs, "line_count"),
                ReconciliationSql.nullableInt(rs, "credit_count"),
                ReconciliationSql.nullableLong(rs, "credit_sum"),
                ReconciliationSql.nullableInt(rs, "debit_count"),
                ReconciliationSql.nullableLong(rs, "debit_sum"),
                rs.getBytes("sha256"),
                rs.getInt("size"),
                ReconciliationSql.instant(rs, "received_at"),
                rs.getString("status"),
                rs.getString("rejection_reason"),
                ReconciliationSql.instant(rs, "validated_at"),
                ReconciliationSql.instant(rs, "reconciled_at"),
                ReconciliationSql.nullableLong(rs, "ledger_balance"),
                ReconciliationSql.nullableLong(rs, "in_transit"),
                ReconciliationSql.nullableLong(rs, "open_amount"),
                ReconciliationSql.nullableLong(rs, "unexplained"),
                ReconciliationSql.nullableInt(rs, "matched_lines"),
                rs.getString("differences"));
    }
}
