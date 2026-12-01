package com.iamcesarcuellar.ledger.payouts.internal;

import com.iamcesarcuellar.ledger.payouts.BatchStatus;
import com.iamcesarcuellar.ledger.payouts.Cutoff;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Batches of payouts and the organization's batch counter, in explicit SQL. The counter is locked first by every cut;
 * a batch's row before its payouts' (ADR 66). A batch's file is written once, with its fingerprint, and never changes.
 */
@Repository
public class BatchRepository {

    private static final String SELECT = """
            SELECT id, organization_id, number, status, cutoff, closed_by, closed_at, participant_id, currency, payout_count,
                   control_sum, message_id, file_name, file_type, file_sha256, octet_length(file_content) AS file_size,
                   send_attempts, last_attempt_at, last_error, bank_file_id, sent_at, status_queried_at, status_queries,
                   answered_at
            FROM payouts.batches
            """;

    private static final RowMapper<Batch> MAPPER = (rs, row) -> new Batch(
            rs.getObject("id", UUID.class),
            rs.getObject("organization_id", UUID.class),
            rs.getInt("number"),
            BatchStatus.fromCode(rs.getString("status")),
            Cutoff.fromCode(rs.getString("cutoff")),
            rs.getObject("closed_by", UUID.class),
            PayoutsSql.instant(rs, "closed_at"),
            rs.getString("participant_id"),
            rs.getString("currency"),
            rs.getInt("payout_count"),
            rs.getLong("control_sum"),
            rs.getString("message_id"),
            rs.getString("file_name"),
            rs.getString("file_type"),
            rs.getBytes("file_sha256"),
            rs.getInt("file_size"),
            rs.getInt("send_attempts"),
            PayoutsSql.instant(rs, "last_attempt_at"),
            rs.getString("last_error"),
            rs.getString("bank_file_id"),
            PayoutsSql.instant(rs, "sent_at"),
            PayoutsSql.instant(rs, "status_queried_at"),
            rs.getInt("status_queries"),
            PayoutsSql.instant(rs, "answered_at"));

    private final JdbcClient jdbc;

    public BatchRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Locks the organization's batch counter, creating it at zero the first time, and returns its last number. */
    public int lockCounter(UUID organizationId, Instant now) {
        jdbc.sql("""
                        INSERT INTO payouts.batch_counters (organization_id, last_number, updated_at)
                        VALUES (:organizationId, 0, :now) ON CONFLICT (organization_id) DO NOTHING""")
                .param("organizationId", organizationId)
                .param("now", PayoutsSql.timestamp(now))
                .update();
        return jdbc.sql(
                        "SELECT last_number FROM payouts.batch_counters WHERE organization_id = :organizationId FOR UPDATE")
                .param("organizationId", organizationId)
                .query(Integer.class)
                .single();
    }

    public void advanceCounter(UUID organizationId, int number, Instant now) {
        jdbc.sql(
                        "UPDATE payouts.batch_counters SET last_number = :number, updated_at = :now WHERE organization_id = :organizationId")
                .param("organizationId", organizationId)
                .param("number", number)
                .param("now", PayoutsSql.timestamp(now))
                .update();
    }

    /** Writes the batch, closed, with its file and the file's SHA-256; the database checks that the two match. */
    public void insert(Batch batch, byte[] content) {
        jdbc.sql("""
                        INSERT INTO payouts.batches (id, organization_id, number, status, cutoff, closed_by, closed_at,
                            participant_id, currency, payout_count, control_sum, message_id, file_name, file_type, file_content,
                            file_sha256)
                        VALUES (:id, :organizationId, :number, 'closed', :cutoff, :closedBy, :closedAt, :participantId, :currency,
                            :payoutCount, :controlSum, :messageId, :fileName, :fileType, :content, :sha256)""")
                .param("id", batch.id())
                .param("organizationId", batch.organizationId())
                .param("number", batch.number())
                .param("cutoff", batch.cutoff().code())
                .param("closedBy", batch.closedBy())
                .param("closedAt", PayoutsSql.timestamp(batch.closedAt()))
                .param("participantId", batch.participantId())
                .param("currency", batch.currency())
                .param("payoutCount", batch.payoutCount())
                .param("controlSum", batch.controlSum())
                .param("messageId", batch.messageId())
                .param("fileName", batch.fileName())
                .param("fileType", batch.fileType())
                .param("content", content)
                .param("sha256", batch.fileSha256())
                .update();
    }

    public Optional<Batch> find(UUID organizationId, UUID batchId) {
        return jdbc.sql(SELECT + "WHERE organization_id = :organizationId AND id = :id")
                .param("organizationId", organizationId)
                .param("id", batchId)
                .query(MAPPER)
                .optional();
    }

    public Optional<Batch> lock(UUID batchId) {
        return jdbc.sql(SELECT + "WHERE id = :id FOR UPDATE")
                .param("id", batchId)
                .query(MAPPER)
                .optional();
    }

    public Optional<Batch> byMessage(UUID organizationId, String messageId) {
        return jdbc.sql(SELECT + "WHERE organization_id = :organizationId AND message_id = :messageId")
                .param("organizationId", organizationId)
                .param("messageId", messageId)
                .query(MAPPER)
                .optional();
    }

    /** The numbers of the organization's batches with these identifiers. */
    public java.util.Map<UUID, Integer> numbers(UUID organizationId, java.util.Collection<UUID> batchIds) {
        java.util.Map<UUID, Integer> found = new java.util.HashMap<>();
        if (batchIds.isEmpty()) {
            return found;
        }
        jdbc.sql("SELECT id, number FROM payouts.batches WHERE organization_id = :organizationId AND id IN (:ids)")
                .param("organizationId", organizationId)
                .param("ids", List.copyOf(batchIds))
                .query((rs, row) -> found.put(rs.getObject("id", UUID.class), rs.getInt("number")))
                .list();
        return found;
    }

    /** The bytes of the batch's file, the same every time. */
    public Optional<byte[]> file(UUID organizationId, UUID batchId) {
        return jdbc.sql("SELECT file_content FROM payouts.batches WHERE organization_id = :organizationId AND id = :id")
                .param("organizationId", organizationId)
                .param("id", batchId)
                .query((rs, row) -> rs.getBytes("file_content"))
                .optional();
    }

    /** Newest first, paged by identifier. */
    public List<Batch> page(UUID organizationId, BatchStatus status, UUID after, int limit) {
        StringBuilder sql = new StringBuilder(SELECT).append("WHERE organization_id = :organizationId");
        if (status != null) {
            sql.append(" AND status = :status");
        }
        if (after != null) {
            sql.append(" AND id < :after");
        }
        sql.append(" ORDER BY id DESC LIMIT :limit");
        JdbcClient.StatementSpec statement =
                jdbc.sql(sql.toString()).param("organizationId", organizationId).param("limit", limit);
        if (status != null) {
            statement = statement.param("status", status.code());
        }
        if (after != null) {
            statement = statement.param("after", after);
        }
        return statement.query(MAPPER).list();
    }

    /**
     * Batches whose file the bank has not acknowledged yet: those never tried first, then the one tried longest ago, so
     * that batches the bank keeps refusing never hold back a newer one.
     */
    public List<Batch> unsent(int limit) {
        return jdbc.sql(SELECT + "WHERE status = 'closed' ORDER BY last_attempt_at NULLS FIRST, id LIMIT :limit")
                .param("limit", limit)
                .query(MAPPER)
                .list();
    }

    /** Sent batches the bank has not answered whole, sent before {@code sentBefore}, not asked about since {@code askedBefore}. */
    public List<Batch> unanswered(Instant sentBefore, Instant askedBefore, int limit) {
        return jdbc.sql(SELECT + """
                        WHERE status = 'sent' AND sent_at < :sentBefore
                            AND (status_queried_at IS NULL OR status_queried_at < :askedBefore)
                        ORDER BY sent_at LIMIT :limit""")
                .param("sentBefore", PayoutsSql.timestamp(sentBefore))
                .param("askedBefore", PayoutsSql.timestamp(askedBefore))
                .param("limit", limit)
                .query(MAPPER)
                .list();
    }

    /** Sent batches of the organization that may be answered whole now. */
    public List<UUID> sentOf(UUID organizationId) {
        return jdbc.sql(
                        "SELECT id FROM payouts.batches WHERE organization_id = :organizationId AND status = 'sent' ORDER BY id")
                .param("organizationId", organizationId)
                .query(UUID.class)
                .list();
    }

    public void attempted(UUID batchId, String error, Instant now) {
        jdbc.sql("""
                        UPDATE payouts.batches SET send_attempts = send_attempts + 1, last_attempt_at = :now,
                            last_error = :error
                        WHERE id = :id AND status = 'closed'""")
                .param("id", batchId)
                .param("now", PayoutsSql.timestamp(now))
                .param("error", error == null ? null : error.length() > 300 ? error.substring(0, 300) : error)
                .update();
    }

    public void sent(UUID batchId, String bankFileId, Instant now) {
        jdbc.sql("""
                        UPDATE payouts.batches SET status = 'sent', sent_at = :now, bank_file_id = :bankFileId,
                            send_attempts = send_attempts + 1, last_attempt_at = :now, last_error = NULL
                        WHERE id = :id AND status = 'closed'""")
                .param("id", batchId)
                .param("now", PayoutsSql.timestamp(now))
                .param("bankFileId", bankFileId)
                .update();
    }

    public void queried(UUID batchId, Instant now) {
        jdbc.sql("""
                        UPDATE payouts.batches SET status_queried_at = :now, status_queries = status_queries + 1
                        WHERE id = :id AND status = 'sent'""")
                .param("id", batchId)
                .param("now", PayoutsSql.timestamp(now))
                .update();
    }

    public void answered(UUID batchId, Instant now) {
        jdbc.sql(
                        "UPDATE payouts.batches SET status = 'answered', answered_at = :now WHERE id = :id AND status = 'sent'")
                .param("id", batchId)
                .param("now", PayoutsSql.timestamp(now))
                .update();
    }

    /** How many batches wait to be sent and how many wait for the bank's answer, over every organization. */
    public record Backlog(long unsent, long unanswered) {}

    public Backlog backlog() {
        return jdbc.sql("""
                        SELECT count(*) FILTER (WHERE status = 'closed') AS unsent,
                               count(*) FILTER (WHERE status = 'sent') AS unanswered
                        FROM payouts.batches WHERE status IN ('closed', 'sent')""")
                .query((rs, row) -> new Backlog(rs.getLong("unsent"), rs.getLong("unanswered")))
                .single();
    }
}
