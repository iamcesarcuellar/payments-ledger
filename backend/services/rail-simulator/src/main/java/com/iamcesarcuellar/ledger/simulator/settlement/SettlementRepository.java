package com.iamcesarcuellar.ledger.simulator.settlement;

import com.iamcesarcuellar.ledger.common.ids.Ids;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The rail's settlement day and its files, in explicit SQL (V004): the settlement date, what each ledger participant
 * settled on each date, the files written at each close with their lines, the differences put in them, each
 * participant's mailbox, what was asked for the next file and the mailbox's fault.
 */
@Repository
public class SettlementRepository {

    /** The settlement date in force, how many closes there were, and when the last one was (or the migration). */
    public record Day(LocalDate settlementDate, int closes, Instant updatedAt) {}

    /** One operation a ledger participant settled: a transfer it received (credit) or a return it sent (debit). */
    public record Settlement(
            UUID id,
            String participantId,
            String kind,
            UUID transferId,
            UUID returnId,
            String direction,
            long amount,
            String currency,
            String reference,
            String endToEndId,
            String originalTransactionId,
            LocalDate settlementDate,
            Instant settledAt) {

        public boolean isCredit() {
            return "credit".equals(direction);
        }
    }

    /** A settlement file, as it was written once. */
    public record Statement(
            UUID id,
            String participantId,
            int sequence,
            LocalDate settlementDate,
            String messageId,
            Instant periodFrom,
            Instant periodTo,
            long openingBalance,
            long closingBalance,
            int creditCount,
            long creditSum,
            int debitCount,
            long debitSum,
            byte[] sha256,
            int size,
            Instant createdAt) {}

    /** One line of a file: a settlement (or its copy), or a phantom with no settlement. */
    public record StatementLine(
            int lineNo,
            UUID settlementId,
            boolean copy,
            String kind,
            String direction,
            long amount,
            String reference,
            String endToEndId,
            String originalTransactionId,
            LocalDate settlementDate,
            Instant settledAt) {}

    /** A difference the simulator put in a file, or could not put. */
    public record Difference(
            UUID id,
            UUID statementId,
            String participantId,
            String kind,
            boolean applied,
            String reference,
            UUID settlementId,
            String direction,
            Long settledAmount,
            Long fileAmount,
            Integer lineNo,
            String note,
            Instant createdAt) {}

    /** An entry of a participant's mailbox. */
    public record MailboxEntry(
            String participantId, long sequence, UUID statementId, boolean repeated, Instant publishedAt) {}

    /** What was asked for a participant's next file: how many lines of each kind of difference. */
    public record Request(
            String participantId, int omitted, int phantom, int altered, int duplicate, int late, Instant requestedAt) {

        public static Request none(String participantId) {
            return new Request(participantId, 0, 0, 0, 0, 0, null);
        }

        public boolean isEmpty() {
            return omitted + phantom + altered + duplicate + late == 0;
        }
    }

    /** A closed day and what its close did. */
    public record Close(
            LocalDate settlementDate,
            LocalDate nextDate,
            Instant closedAt,
            int files,
            int lines,
            int differences,
            boolean repeated) {}

    /** The mailbox's fault: off, for the next close (next) or on until switched off. */
    public record Fault(String kind, String mode, Instant updatedAt) {}

    private static final String SETTLEMENT = """
            SELECT id, participant_id, kind, transfer_id, return_id, direction, amount, currency, reference, end_to_end_id,
                   original_transaction_id, settlement_date, settled_at
            FROM rail.settlements
            """;

    private static final RowMapper<Settlement> SETTLEMENT_MAPPER = (rs, row) -> new Settlement(
            rs.getObject("id", UUID.class),
            rs.getString("participant_id"),
            rs.getString("kind"),
            rs.getObject("transfer_id", UUID.class),
            rs.getObject("return_id", UUID.class),
            rs.getString("direction"),
            rs.getLong("amount"),
            rs.getString("currency"),
            rs.getString("reference"),
            rs.getString("end_to_end_id"),
            rs.getString("original_transaction_id"),
            rs.getObject("settlement_date", LocalDate.class),
            instant(rs, "settled_at"));

    private static final String STATEMENT = """
            SELECT id, participant_id, sequence, settlement_date, message_id, period_from, period_to, opening_balance,
                   closing_balance, credit_count, credit_sum, debit_count, debit_sum, sha256, octet_length(content) AS size,
                   created_at
            FROM rail.statements
            """;

    private static final RowMapper<Statement> STATEMENT_MAPPER = (rs, row) -> new Statement(
            rs.getObject("id", UUID.class),
            rs.getString("participant_id"),
            rs.getInt("sequence"),
            rs.getObject("settlement_date", LocalDate.class),
            rs.getString("message_id"),
            instant(rs, "period_from"),
            instant(rs, "period_to"),
            rs.getLong("opening_balance"),
            rs.getLong("closing_balance"),
            rs.getInt("credit_count"),
            rs.getLong("credit_sum"),
            rs.getInt("debit_count"),
            rs.getLong("debit_sum"),
            rs.getBytes("sha256"),
            rs.getInt("size"),
            instant(rs, "created_at"));

    private static final RowMapper<Difference> DIFFERENCE_MAPPER = (rs, row) -> new Difference(
            rs.getObject("id", UUID.class),
            rs.getObject("statement_id", UUID.class),
            rs.getString("participant_id"),
            rs.getString("kind"),
            rs.getBoolean("applied"),
            rs.getString("reference"),
            rs.getObject("settlement_id", UUID.class),
            rs.getString("direction"),
            nullableLong(rs, "settled_amount"),
            nullableLong(rs, "file_amount"),
            (Integer) rs.getObject("line_no"),
            rs.getString("note"),
            instant(rs, "created_at"));

    private final JdbcClient jdbc;

    public SettlementRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    // The settlement date.

    /** The date an operation settling now takes, read under a shared lock that a close waits for. */
    public LocalDate dateForSettling() {
        return jdbc.sql("SELECT settlement_date FROM rail.settlement_day FOR SHARE")
                .query(LocalDate.class)
                .single();
    }

    public Day day() {
        return jdbc.sql("SELECT settlement_date, closes, updated_at FROM rail.settlement_day")
                .query((rs, row) -> new Day(
                        rs.getObject("settlement_date", LocalDate.class),
                        rs.getInt("closes"),
                        instant(rs, "updated_at")))
                .single();
    }

    /** The day, locked until the close's transaction ends: every settlement in flight finishes first. */
    Day lockDay() {
        return jdbc.sql("SELECT settlement_date, closes, updated_at FROM rail.settlement_day FOR UPDATE")
                .query((rs, row) -> new Day(
                        rs.getObject("settlement_date", LocalDate.class),
                        rs.getInt("closes"),
                        instant(rs, "updated_at")))
                .single();
    }

    void advance(LocalDate next, Instant closedAt) {
        jdbc.sql("UPDATE rail.settlement_day SET settlement_date = :next, closes = closes + 1, updated_at = :now")
                .param("next", next)
                .param("now", timestamp(closedAt))
                .update();
    }

    void recordClose(Close close) {
        jdbc.sql("""
                        INSERT INTO rail.settlement_closes (settlement_date, next_date, closed_at, files, lines, differences,
                            repeated)
                        VALUES (:date, :next, :closedAt, :files, :lines, :differences, :repeated)""")
                .param("date", close.settlementDate())
                .param("next", close.nextDate())
                .param("closedAt", timestamp(close.closedAt()))
                .param("files", close.files())
                .param("lines", close.lines())
                .param("differences", close.differences())
                .param("repeated", close.repeated())
                .update();
    }

    public List<Close> closes(int limit) {
        return jdbc.sql("""
                        SELECT settlement_date, next_date, closed_at, files, lines, differences, repeated
                        FROM rail.settlement_closes ORDER BY settlement_date DESC LIMIT :limit""")
                .param("limit", limit)
                .query((rs, row) -> new Close(
                        rs.getObject("settlement_date", LocalDate.class),
                        rs.getObject("next_date", LocalDate.class),
                        instant(rs, "closed_at"),
                        rs.getInt("files"),
                        rs.getInt("lines"),
                        rs.getInt("differences"),
                        rs.getBoolean("repeated")))
                .list();
    }

    // What each ledger participant settled.

    /** Writes the settlement of a transfer to a ledger participant, in the transaction that settled it. */
    public void recordTransfer(UUID transferId, LocalDate date) {
        jdbc.sql("""
                        INSERT INTO rail.settlements (id, participant_id, kind, transfer_id, return_id, direction, amount,
                            currency, reference, end_to_end_id, original_transaction_id, settlement_date, settled_at)
                        SELECT :id, t.creditor_participant, 'transfer', t.id, NULL, 'credit', t.amount, t.currency, t.id::text,
                               t.end_to_end_id, NULL, :date, t.resolved_at
                        FROM rail.transfers t
                        JOIN rail.participants p ON p.id = t.creditor_participant AND p.kind = 'ledger'
                        WHERE t.id = :transferId AND t.status = 'settled'""")
                .param("id", Ids.newId())
                .param("transferId", transferId)
                .param("date", date)
                .update();
    }

    /** Writes the settlement of a return a ledger participant sent, in the transaction that settled it. */
    public void recordReturn(UUID returnId, LocalDate date) {
        jdbc.sql("""
                        INSERT INTO rail.settlements (id, participant_id, kind, transfer_id, return_id, direction, amount,
                            currency, reference, end_to_end_id, original_transaction_id, settlement_date, settled_at)
                        SELECT :id, r.participant_id, 'return', r.transfer_id, r.id, 'debit', r.amount, r.currency, r.return_id,
                               NULL, r.transfer_id::text, :date, r.received_at
                        FROM rail.returns r
                        JOIN rail.participants p ON p.id = r.participant_id AND p.kind = 'ledger'
                        WHERE r.id = :returnId AND r.status = 'settled'""")
                .param("id", Ids.newId())
                .param("returnId", returnId)
                .param("date", date)
                .update();
    }

    /** What the participant settled on that date and no file carries yet, in the order of their references. */
    List<Settlement> settledOn(String participantId, LocalDate date) {
        return jdbc.sql(SETTLEMENT + """
                        WHERE participant_id = :participant AND settlement_date = :date
                          AND NOT EXISTS (SELECT 1 FROM rail.statement_lines l WHERE l.settlement_id = rail.settlements.id)
                          AND NOT EXISTS (SELECT 1 FROM rail.statement_differences d WHERE d.settlement_id = rail.settlements.id)
                        ORDER BY reference, id""")
                .param("participant", participantId)
                .param("date", date)
                .query(SETTLEMENT_MAPPER)
                .list();
    }

    /** The settlements a file held back as late: the next file carries them. */
    List<Settlement> lateFrom(UUID statementId) {
        return jdbc.sql(SETTLEMENT + """
                        WHERE id IN (SELECT settlement_id FROM rail.statement_differences
                                     WHERE statement_id = :statement AND kind = 'late' AND applied)
                        ORDER BY reference, id""")
                .param("statement", statementId)
                .query(SETTLEMENT_MAPPER)
                .list();
    }

    // Files.

    public Optional<Statement> lastStatement(String participantId) {
        return jdbc.sql(STATEMENT + "WHERE participant_id = :participant ORDER BY sequence DESC LIMIT 1")
                .param("participant", participantId)
                .query(STATEMENT_MAPPER)
                .optional();
    }

    public Optional<Statement> statement(UUID id) {
        return jdbc.sql(STATEMENT + "WHERE id = :id")
                .param("id", id)
                .query(STATEMENT_MAPPER)
                .optional();
    }

    public Optional<byte[]> content(UUID id) {
        return jdbc.sql("SELECT content FROM rail.statements WHERE id = :id")
                .param("id", id)
                .query(byte[].class)
                .optional();
    }

    /** The files of one participant, or of all, newest first. */
    public List<Statement> statements(String participantId, int limit) {
        return jdbc.sql(STATEMENT + (participantId == null ? "" : "WHERE participant_id = :participant ")
                        + "ORDER BY created_at DESC, participant_id DESC LIMIT :limit")
                .param("participant", participantId)
                .param("limit", limit)
                .query(STATEMENT_MAPPER)
                .list();
    }

    void insertStatement(Statement statement, byte[] content) {
        jdbc.sql("""
                        INSERT INTO rail.statements (id, participant_id, sequence, settlement_date, message_id, period_from,
                            period_to, opening_balance, closing_balance, credit_count, credit_sum, debit_count, debit_sum,
                            content, sha256, created_at)
                        VALUES (:id, :participant, :sequence, :date, :messageId, :from, :to, :opening, :closing, :creditCount,
                            :creditSum, :debitCount, :debitSum, :content, :sha256, :createdAt)""")
                .param("id", statement.id())
                .param("participant", statement.participantId())
                .param("sequence", statement.sequence())
                .param("date", statement.settlementDate())
                .param("messageId", statement.messageId())
                .param("from", timestamp(statement.periodFrom()))
                .param("to", timestamp(statement.periodTo()))
                .param("opening", statement.openingBalance())
                .param("closing", statement.closingBalance())
                .param("creditCount", statement.creditCount())
                .param("creditSum", statement.creditSum())
                .param("debitCount", statement.debitCount())
                .param("debitSum", statement.debitSum())
                .param("content", content)
                .param("sha256", statement.sha256())
                .param("createdAt", timestamp(statement.createdAt()))
                .update();
    }

    void insertLine(UUID statementId, StatementLine line) {
        jdbc.sql("""
                        INSERT INTO rail.statement_lines (statement_id, line_no, settlement_id, copy, kind, direction, amount,
                            reference, end_to_end_id, original_transaction_id, settlement_date, settled_at)
                        VALUES (:statement, :lineNo, :settlement, :copy, :kind, :direction, :amount, :reference, :endToEnd,
                            :original, :date, :settledAt)""")
                .param("statement", statementId)
                .param("lineNo", line.lineNo())
                .param("settlement", line.settlementId(), Types.OTHER)
                .param("copy", line.copy())
                .param("kind", line.kind())
                .param("direction", line.direction())
                .param("amount", line.amount())
                .param("reference", line.reference())
                .param("endToEnd", line.endToEndId(), Types.VARCHAR)
                .param("original", line.originalTransactionId(), Types.VARCHAR)
                .param("date", line.settlementDate())
                .param("settledAt", timestamp(line.settledAt()))
                .update();
    }

    public List<StatementLine> lines(UUID statementId) {
        return jdbc.sql("""
                        SELECT line_no, settlement_id, copy, kind, direction, amount, reference, end_to_end_id,
                               original_transaction_id, settlement_date, settled_at
                        FROM rail.statement_lines WHERE statement_id = :statement ORDER BY line_no""")
                .param("statement", statementId)
                .query((rs, row) -> new StatementLine(
                        rs.getInt("line_no"),
                        rs.getObject("settlement_id", UUID.class),
                        rs.getBoolean("copy"),
                        rs.getString("kind"),
                        rs.getString("direction"),
                        rs.getLong("amount"),
                        rs.getString("reference"),
                        rs.getString("end_to_end_id"),
                        rs.getString("original_transaction_id"),
                        rs.getObject("settlement_date", LocalDate.class),
                        instant(rs, "settled_at")))
                .list();
    }

    // Differences.

    void insertDifference(Difference difference) {
        jdbc.sql("""
                        INSERT INTO rail.statement_differences (id, statement_id, participant_id, kind, applied, reference,
                            settlement_id, direction, settled_amount, file_amount, line_no, note, created_at)
                        VALUES (:id, :statement, :participant, :kind, :applied, :reference, :settlement, :direction, :settled,
                            :file, :lineNo, :note, :createdAt)""")
                .param("id", difference.id())
                .param("statement", difference.statementId())
                .param("participant", difference.participantId())
                .param("kind", difference.kind())
                .param("applied", difference.applied())
                .param("reference", difference.reference(), Types.VARCHAR)
                .param("settlement", difference.settlementId(), Types.OTHER)
                .param("direction", difference.direction(), Types.VARCHAR)
                .param("settled", difference.settledAmount(), Types.BIGINT)
                .param("file", difference.fileAmount(), Types.BIGINT)
                .param("lineNo", difference.lineNo(), Types.INTEGER)
                .param("note", difference.note(), Types.VARCHAR)
                .param("createdAt", timestamp(difference.createdAt()))
                .update();
    }

    /** The differences put in the files of one participant, or of all, or of one file; newest file first. */
    public List<Difference> differences(String participantId, UUID statementId, int limit) {
        StringBuilder sql = new StringBuilder("""
                SELECT d.id, d.statement_id, d.participant_id, d.kind, d.applied, d.reference, d.settlement_id, d.direction,
                       d.settled_amount, d.file_amount, d.line_no, d.note, d.created_at
                FROM rail.statement_differences d JOIN rail.statements s ON s.id = d.statement_id
                WHERE true""");
        if (participantId != null) {
            sql.append(" AND d.participant_id = :participant");
        }
        if (statementId != null) {
            sql.append(" AND d.statement_id = :statement");
        }
        sql.append(" ORDER BY s.created_at DESC, d.participant_id, d.kind, d.reference NULLS LAST, d.id LIMIT :limit");
        return jdbc.sql(sql.toString())
                .param("participant", participantId)
                .param("statement", statementId, Types.OTHER)
                .param("limit", limit)
                .query(DIFFERENCE_MAPPER)
                .list();
    }

    // Mailbox.

    long nextMailboxSequence(String participantId) {
        return jdbc.sql("SELECT coalesce(max(sequence), 0) + 1 FROM rail.mailbox WHERE participant_id = :participant")
                .param("participant", participantId)
                .query(Long.class)
                .single();
    }

    void publish(String participantId, long sequence, UUID statementId, boolean repeated, Instant now) {
        jdbc.sql("""
                        INSERT INTO rail.mailbox (participant_id, sequence, statement_id, repeated, published_at)
                        VALUES (:participant, :sequence, :statement, :repeated, :now)""")
                .param("participant", participantId)
                .param("sequence", sequence)
                .param("statement", statementId)
                .param("repeated", repeated)
                .param("now", timestamp(now))
                .update();
    }

    /** The participant's mailbox after the cursor, oldest first, with each entry's file. */
    public List<MailboxEntry> mailbox(String participantId, long after, int limit) {
        return jdbc.sql("""
                        SELECT participant_id, sequence, statement_id, repeated, published_at FROM rail.mailbox
                        WHERE participant_id = :participant AND sequence > :after ORDER BY sequence LIMIT :limit""")
                .param("participant", participantId)
                .param("after", after)
                .param("limit", limit)
                .query((rs, row) -> new MailboxEntry(
                        rs.getString("participant_id"),
                        rs.getLong("sequence"),
                        rs.getObject("statement_id", UUID.class),
                        rs.getBoolean("repeated"),
                        instant(rs, "published_at")))
                .list();
    }

    // What is asked for the next file.

    public List<Request> requests() {
        return jdbc.sql("""
                        SELECT participant_id, omitted, phantom, altered, duplicate, late, requested_at
                        FROM rail.statement_requests ORDER BY participant_id""").query((rs, row) -> request(rs)).list();
    }

    public void setRequest(Request request) {
        if (request.isEmpty()) {
            jdbc.sql("DELETE FROM rail.statement_requests WHERE participant_id = :participant")
                    .param("participant", request.participantId())
                    .update();
            return;
        }
        jdbc.sql("""
                        INSERT INTO rail.statement_requests (participant_id, omitted, phantom, altered, duplicate, late,
                            requested_at)
                        VALUES (:participant, :omitted, :phantom, :altered, :duplicate, :late, :now)
                        ON CONFLICT (participant_id) DO UPDATE SET omitted = EXCLUDED.omitted, phantom = EXCLUDED.phantom,
                            altered = EXCLUDED.altered, duplicate = EXCLUDED.duplicate, late = EXCLUDED.late,
                            requested_at = EXCLUDED.requested_at""")
                .param("participant", request.participantId())
                .param("omitted", request.omitted())
                .param("phantom", request.phantom())
                .param("altered", request.altered())
                .param("duplicate", request.duplicate())
                .param("late", request.late())
                .param("now", timestamp(request.requestedAt()))
                .update();
    }

    /** Takes what was asked for the participant's next file: the close that builds it consumes it. */
    Request takeRequest(String participantId) {
        return jdbc.sql("""
                        DELETE FROM rail.statement_requests WHERE participant_id = :participant
                        RETURNING participant_id, omitted, phantom, altered, duplicate, late, requested_at""")
                .param("participant", participantId)
                .query((rs, row) -> request(rs))
                .optional()
                .orElse(Request.none(participantId));
    }

    // The mailbox's fault.

    public List<Fault> faults() {
        return jdbc.sql("SELECT kind, mode, updated_at FROM rail.mailbox_faults ORDER BY kind")
                .query((rs, row) -> new Fault(rs.getString("kind"), rs.getString("mode"), instant(rs, "updated_at")))
                .list();
    }

    public void setFault(String kind, String mode, Instant now) {
        jdbc.sql("UPDATE rail.mailbox_faults SET mode = :mode, updated_at = :now WHERE kind = :kind")
                .param("kind", kind)
                .param("mode", mode)
                .param("now", timestamp(now))
                .update();
    }

    /** Whether the fault acts on this close; one switched on for the next close only goes off now. */
    boolean takeFault(String kind, Instant now) {
        String mode = jdbc.sql("SELECT mode FROM rail.mailbox_faults WHERE kind = :kind FOR UPDATE")
                .param("kind", kind)
                .query(String.class)
                .optional()
                .orElse("off");
        if ("next".equals(mode)) {
            setFault(kind, "off", now);
        }
        return !"off".equals(mode);
    }

    // Positions.

    /** A ledger participant's net position at the rail, received minus sent, in COP. */
    public long railPosition(String participantId) {
        return jdbc.sql("""
                        SELECT coalesce(sum(received - sent), 0) FROM rail.positions
                        WHERE participant_id = :participant AND currency = 'COP'""")
                .param("participant", participantId)
                .query(Long.class)
                .single();
    }

    private static Request request(ResultSet rs) throws SQLException {
        return new Request(
                rs.getString("participant_id"),
                rs.getInt("omitted"),
                rs.getInt("phantom"),
                rs.getInt("altered"),
                rs.getInt("duplicate"),
                rs.getInt("late"),
                instant(rs, "requested_at"));
    }

    private static Long nullableLong(ResultSet rs, String column) throws SQLException {
        long value = rs.getLong(column);
        return rs.wasNull() ? null : value;
    }

    static OffsetDateTime timestamp(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
