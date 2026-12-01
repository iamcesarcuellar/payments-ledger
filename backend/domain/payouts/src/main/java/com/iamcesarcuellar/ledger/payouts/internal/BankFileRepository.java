package com.iamcesarcuellar.ledger.payouts.internal;

import com.iamcesarcuellar.ledger.payouts.BankReason;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * What the ledger took from the bank, in explicit SQL: each organization's cursor in the bank's outbox, the files taken,
 * what each transaction of a file did, and the returns that wait for their payout to be paid.
 */
@Repository
public class BankFileRepository {

    private static final String SELECT = """
            SELECT id, organization_id, bank_file_id, sequence, file_type, message_id, sha256, received_at, status, applied_at
            FROM payouts.bank_files
            """;

    private static final RowMapper<BankFile> MAPPER = (rs, row) -> new BankFile(
            rs.getObject("id", UUID.class),
            rs.getObject("organization_id", UUID.class),
            rs.getString("bank_file_id"),
            rs.getLong("sequence"),
            rs.getString("file_type"),
            rs.getString("message_id"),
            rs.getBytes("sha256"),
            PayoutsSql.instant(rs, "received_at"),
            rs.getString("status"),
            PayoutsSql.instant(rs, "applied_at"));

    /** An organization's place in the bank's outbox. */
    public record Cursor(UUID organizationId, String participantId, long lastSequence) {}

    /** What a transaction of a file did: its outcome, and what the bank said of which payout. */
    public record Answer(
            UUID fileId,
            int position,
            String endToEndId,
            UUID payoutId,
            String answer,
            String reason,
            String outcome,
            Instant recordedAt) {}

    /** A return that waits for its payout to be paid. */
    public record WaitingReturn(
            UUID payoutId, UUID organizationId, UUID fileId, String messageId, BankReason reason, Instant receivedAt) {}

    private final JdbcClient jdbc;

    public BankFileRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Starts reading the organization's outbox from its beginning, once. */
    public void ensureCursor(UUID organizationId, String participantId, Instant now) {
        jdbc.sql("""
                        INSERT INTO payouts.bank_cursors (organization_id, participant_id, last_sequence, updated_at)
                        VALUES (:organizationId, :participantId, 0, :now) ON CONFLICT (organization_id) DO NOTHING""")
                .param("organizationId", organizationId)
                .param("participantId", participantId)
                .param("now", PayoutsSql.timestamp(now))
                .update();
    }

    public List<Cursor> cursors() {
        return jdbc.sql(
                        "SELECT organization_id, participant_id, last_sequence FROM payouts.bank_cursors ORDER BY organization_id")
                .query((rs, row) -> new Cursor(
                        rs.getObject("organization_id", UUID.class),
                        rs.getString("participant_id"),
                        rs.getLong("last_sequence")))
                .list();
    }

    public Optional<Cursor> lockCursor(UUID organizationId) {
        return jdbc.sql("""
                        SELECT organization_id, participant_id, last_sequence FROM payouts.bank_cursors
                        WHERE organization_id = :organizationId FOR UPDATE""")
                .param("organizationId", organizationId)
                .query((rs, row) -> new Cursor(
                        rs.getObject("organization_id", UUID.class),
                        rs.getString("participant_id"),
                        rs.getLong("last_sequence")))
                .optional();
    }

    public void advance(UUID organizationId, long sequence, Instant now) {
        jdbc.sql("""
                        UPDATE payouts.bank_cursors SET last_sequence = greatest(last_sequence, :sequence), polled_at = :now,
                            updated_at = :now
                        WHERE organization_id = :organizationId""")
                .param("organizationId", organizationId)
                .param("sequence", sequence)
                .param("now", PayoutsSql.timestamp(now))
                .update();
    }

    public void polled(UUID organizationId, Instant now) {
        jdbc.sql("UPDATE payouts.bank_cursors SET polled_at = :now WHERE organization_id = :organizationId")
                .param("organizationId", organizationId)
                .param("now", PayoutsSql.timestamp(now))
                .update();
    }

    /** Keeps a file taken from the bank; false when it was taken already. */
    public boolean insert(BankFile file, byte[] content) {
        return jdbc.sql("""
                        INSERT INTO payouts.bank_files (id, organization_id, bank_file_id, sequence, file_type, message_id, sha256,
                            content, received_at, status)
                        VALUES (:id, :organizationId, :bankFileId, :sequence, :fileType, :messageId, :sha256, :content,
                            :receivedAt, 'received')
                        ON CONFLICT (organization_id, bank_file_id) DO NOTHING""")
                        .param("id", file.id())
                        .param("organizationId", file.organizationId())
                        .param("bankFileId", file.bankFileId())
                        .param("sequence", file.sequence())
                        .param("fileType", file.fileType())
                        .param("messageId", file.messageId())
                        .param("sha256", file.sha256())
                        .param("content", content)
                        .param("receivedAt", PayoutsSql.timestamp(file.receivedAt()))
                        .update()
                == 1;
    }

    /** Files taken and not applied yet, in the order the bank published them. */
    public List<BankFile> pending(int limit) {
        return jdbc.sql(SELECT + "WHERE status = 'received' ORDER BY organization_id, sequence LIMIT :limit")
                .param("limit", limit)
                .query(MAPPER)
                .list();
    }

    public Optional<BankFile> lock(UUID fileId) {
        return jdbc.sql(SELECT + "WHERE id = :id FOR UPDATE")
                .param("id", fileId)
                .query(MAPPER)
                .optional();
    }

    public byte[] content(UUID fileId) {
        return jdbc.sql("SELECT content FROM payouts.bank_files WHERE id = :id")
                .param("id", fileId)
                .query((rs, row) -> rs.getBytes("content"))
                .single();
    }

    /** Whether another file with the same message of the bank was applied already. */
    public boolean appliedMessage(UUID organizationId, String messageId) {
        return jdbc.sql("""
                        SELECT count(*) FROM payouts.bank_files
                        WHERE organization_id = :organizationId AND message_id = :messageId AND status = 'applied'""")
                        .param("organizationId", organizationId)
                        .param("messageId", messageId)
                        .query(Long.class)
                        .single()
                > 0;
    }

    /** Marks the file applied, repeated or unreadable. */
    public void finish(UUID fileId, String status, Instant now) {
        jdbc.sql(
                        "UPDATE payouts.bank_files SET status = :status, applied_at = :now WHERE id = :id AND status = 'received'")
                .param("id", fileId)
                .param("status", status)
                .param("now", PayoutsSql.timestamp(now))
                .update();
    }

    /** The positions of the file whose transaction is recorded already. */
    public List<Integer> recordedPositions(UUID fileId) {
        return jdbc.sql("SELECT position FROM payouts.bank_answers WHERE file_id = :fileId ORDER BY position")
                .param("fileId", fileId)
                .query(Integer.class)
                .list();
    }

    public void record(Answer answer) {
        jdbc.sql("""
                        INSERT INTO payouts.bank_answers (file_id, position, end_to_end_id, payout_id, answer, reason, outcome,
                            recorded_at)
                        VALUES (:fileId, :position, :endToEndId, :payoutId, :answer, :reason, :outcome, :recordedAt)""")
                .param("fileId", answer.fileId())
                .param("position", answer.position())
                .param("endToEndId", answer.endToEndId())
                .param("payoutId", answer.payoutId(), Types.OTHER)
                .param("answer", answer.answer())
                .param("reason", answer.reason(), Types.VARCHAR)
                .param("outcome", answer.outcome())
                .param("recordedAt", PayoutsSql.timestamp(answer.recordedAt()))
                .update();
    }

    /** Every answer the bank gave about a payout, oldest first. */
    public List<Answer> answersFor(UUID payoutId) {
        return jdbc.sql("""
                        SELECT a.file_id, a.position, a.end_to_end_id, a.payout_id, a.answer, a.reason, a.outcome, a.recorded_at
                        FROM payouts.bank_answers a WHERE a.payout_id = :payoutId ORDER BY a.recorded_at, a.file_id, a.position""")
                .param("payoutId", payoutId)
                .query((rs, row) -> new Answer(
                        rs.getObject("file_id", UUID.class),
                        rs.getInt("position"),
                        rs.getString("end_to_end_id"),
                        rs.getObject("payout_id", UUID.class),
                        rs.getString("answer"),
                        rs.getString("reason"),
                        rs.getString("outcome"),
                        PayoutsSql.instant(rs, "recorded_at")))
                .list();
    }

    /** The files the bank published about the batch's payouts, oldest first. */
    public List<BankFile> filesAbout(UUID batchId) {
        return jdbc.sql(SELECT + """
                        WHERE id IN (SELECT a.file_id FROM payouts.bank_answers a
                                     JOIN payouts.payouts p ON p.id = a.payout_id WHERE p.batch_id = :batchId)
                        ORDER BY sequence""").param("batchId", batchId).query(MAPPER).list();
    }

    public void keepWaiting(WaitingReturn waiting) {
        jdbc.sql("""
                        INSERT INTO payouts.waiting_returns (payout_id, organization_id, file_id, message_id, reason, received_at)
                        VALUES (:payoutId, :organizationId, :fileId, :messageId, :reason, :receivedAt)
                        ON CONFLICT (payout_id) DO NOTHING""")
                .param("payoutId", waiting.payoutId())
                .param("organizationId", waiting.organizationId())
                .param("fileId", waiting.fileId())
                .param("messageId", waiting.messageId())
                .param("reason", waiting.reason().code())
                .param("receivedAt", PayoutsSql.timestamp(waiting.receivedAt()))
                .update();
    }

    /** The return that waits for this payout to be paid, if any. */
    public Optional<WaitingReturn> waitingFor(UUID payoutId) {
        return jdbc.sql("""
                        SELECT payout_id, organization_id, file_id, message_id, reason, received_at FROM payouts.waiting_returns
                        WHERE payout_id = :payoutId AND applied_at IS NULL""")
                .param("payoutId", payoutId)
                .query((rs, row) -> new WaitingReturn(
                        rs.getObject("payout_id", UUID.class),
                        rs.getObject("organization_id", UUID.class),
                        rs.getObject("file_id", UUID.class),
                        rs.getString("message_id"),
                        BankReason.fromCode(rs.getString("reason")),
                        PayoutsSql.instant(rs, "received_at")))
                .optional();
    }

    public void waitingApplied(UUID payoutId, Instant now) {
        jdbc.sql(
                        "UPDATE payouts.waiting_returns SET applied_at = :now WHERE payout_id = :payoutId AND applied_at IS NULL")
                .param("payoutId", payoutId)
                .param("now", PayoutsSql.timestamp(now))
                .update();
    }

    /** How many returns wait for their payout to be paid, over every organization. */
    public long waitingCount() {
        return jdbc.sql("SELECT count(*) FROM payouts.waiting_returns WHERE applied_at IS NULL")
                .query(Long.class)
                .single();
    }
}
