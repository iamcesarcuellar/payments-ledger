package com.iamcesarcuellar.ledger.simulator.rail;

import java.sql.Array;
import java.sql.Types;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Transfers, in explicit SQL. Whether a transfer settles in time is decided by the database's clock in the
 * statement that settles it, never by the processing thread's.
 */
@Repository
public class TransferRepository {

    private static final String SELECT = """
            SELECT id, debtor_participant, creditor_participant, end_to_end_id, order_message_id, delivery_message_id,
                   fingerprint, amount, currency, key_type, key_value, creditor_account, creditor_name, debtor_name,
                   debtor_account, reference, channel, status, reason, faults, creditor_answer, accepted_at, deadline_at,
                   delivered_at, answered_at, resolved_at, notified_at
            FROM rail.transfers
            """;

    private static final RowMapper<Transfer> MAPPER = (rs, row) -> {
        Array faults = rs.getArray("faults");
        return new Transfer(
                rs.getObject("id", UUID.class),
                rs.getString("debtor_participant"),
                rs.getString("creditor_participant"),
                rs.getString("end_to_end_id"),
                rs.getString("order_message_id"),
                rs.getString("delivery_message_id"),
                rs.getBytes("fingerprint"),
                rs.getLong("amount"),
                rs.getString("currency"),
                rs.getString("key_type"),
                rs.getString("key_value"),
                rs.getString("creditor_account"),
                rs.getString("creditor_name"),
                rs.getString("debtor_name"),
                rs.getString("debtor_account"),
                rs.getString("reference"),
                rs.getString("channel"),
                rs.getString("status"),
                rs.getString("reason"),
                faults == null ? List.of() : Arrays.asList((String[]) faults.getArray()),
                rs.getString("creditor_answer"),
                Sql.instant(rs, "accepted_at"),
                Sql.instant(rs, "deadline_at"),
                Sql.instant(rs, "delivered_at"),
                Sql.instant(rs, "answered_at"),
                Sql.instant(rs, "resolved_at"),
                Sql.instant(rs, "notified_at"));
    };

    private final JdbcClient jdbc;

    public TransferRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Transfer> find(UUID id) {
        return jdbc.sql(SELECT + "WHERE id = :id").param("id", id).query(MAPPER).optional();
    }

    public Optional<Transfer> lock(UUID id) {
        return jdbc.sql(SELECT + "WHERE id = :id FOR UPDATE")
                .param("id", id)
                .query(MAPPER)
                .optional();
    }

    public Optional<Transfer> byEndToEnd(String debtorParticipant, String endToEndId) {
        return jdbc.sql(SELECT + "WHERE debtor_participant = :debtor AND end_to_end_id = :endToEnd")
                .param("debtor", debtorParticipant)
                .param("endToEnd", endToEndId)
                .query(MAPPER)
                .optional();
    }

    /** Newest first, after the transfer {@code before} when given. */
    public List<Transfer> page(String participantId, Instant before, int limit) {
        StringBuilder sql = new StringBuilder(SELECT).append("WHERE true");
        if (participantId != null) {
            sql.append(" AND (creditor_participant = :participant OR debtor_participant = :participant)");
        }
        if (before != null) {
            sql.append(" AND accepted_at < :before");
        }
        sql.append(" ORDER BY accepted_at DESC, id DESC LIMIT :limit");
        return jdbc.sql(sql.toString())
                .param("participant", participantId)
                .param("before", Sql.timestamp(before), Types.TIMESTAMP_WITH_TIMEZONE)
                .param("limit", limit)
                .query(MAPPER)
                .list();
    }

    /**
     * Writes the transfer as the rail accepted it: pending with its deadline counted by the database's clock,
     * or rejected at once (never delivered) with its reason. False when the payer already used the end-to-end
     * identifier; a copy arriving at the same moment waits here on the unique index.
     */
    public boolean insert(Transfer transfer, long timeoutMillis) {
        return jdbc.sql("""
                        INSERT INTO rail.transfers (id, debtor_participant, creditor_participant, end_to_end_id, order_message_id,
                            delivery_message_id, fingerprint, amount, currency, key_type, key_value, creditor_account,
                            creditor_name, debtor_name, debtor_account, reference, channel, status, reason, faults,
                            accepted_at, deadline_at, resolved_at)
                        SELECT :id, :debtor, :creditor, :endToEnd, :orderMessage, :deliveryMessage, :fingerprint, :amount,
                            :currency, :keyType, :keyValue, :creditorAccount, :creditorName, :debtorName, :debtorAccount,
                            :reference, :channel, :status, :reason, CAST(:faults AS text[]), now, now + :timeout * interval '1 millisecond',
                            CASE WHEN :status = 'rejected' THEN now END
                        FROM (SELECT clock_timestamp() AS now) clock
                        ON CONFLICT (debtor_participant, end_to_end_id) DO NOTHING""")
                        .param("id", transfer.id())
                        .param("debtor", transfer.debtorParticipant())
                        .param("creditor", transfer.creditorParticipant(), Types.VARCHAR)
                        .param("endToEnd", transfer.endToEndId())
                        .param("orderMessage", transfer.orderMessageId())
                        .param("deliveryMessage", transfer.deliveryMessageId())
                        .param("fingerprint", transfer.fingerprint())
                        .param("amount", transfer.amount())
                        .param("currency", transfer.currency())
                        .param("keyType", transfer.keyType())
                        .param("keyValue", transfer.keyValue())
                        .param("creditorAccount", transfer.creditorAccount(), Types.VARCHAR)
                        .param("creditorName", transfer.creditorName(), Types.VARCHAR)
                        .param("debtorName", transfer.debtorName())
                        .param("debtorAccount", transfer.debtorAccount())
                        .param("reference", transfer.reference(), Types.VARCHAR)
                        .param("channel", transfer.channel())
                        .param("status", transfer.status())
                        .param("reason", transfer.reason(), Types.VARCHAR)
                        .param("faults", "{" + String.join(",", transfer.faults()) + "}")
                        .param("timeout", timeoutMillis)
                        .update()
                == 1;
    }

    public void delivered(UUID id) {
        jdbc.sql("UPDATE rail.transfers SET delivered_at = clock_timestamp() WHERE id = :id AND delivered_at IS NULL")
                .param("id", id)
                .update();
    }

    /** Records the creditor's answer and when it came. */
    public void answered(UUID id, String answer) {
        jdbc.sql("""
                        UPDATE rail.transfers SET creditor_answer = :answer, answered_at = clock_timestamp()
                        WHERE id = :id AND creditor_answer IS NULL""").param("id", id).param("answer", answer).update();
    }

    /** Settles a pending transfer, only before its deadline by the database's clock; false otherwise. */
    public boolean settle(UUID id) {
        return jdbc.sql("""
                        UPDATE rail.transfers t SET status = 'settled', resolved_at = c.now
                        FROM (SELECT clock_timestamp() AS now) c
                        WHERE t.id = :id AND t.status = 'pending' AND c.now < t.deadline_at""").param("id", id).update() == 1;
    }

    /** Rejects a pending transfer with its reason; a rejection for time only once the deadline has passed. */
    public boolean reject(UUID id, String reason) {
        return jdbc.sql("""
                        UPDATE rail.transfers t SET status = 'rejected', reason = :reason, resolved_at = c.now
                        FROM (SELECT clock_timestamp() AS now) c
                        WHERE t.id = :id AND t.status = 'pending'
                            AND (:reason NOT IN ('AB05', 'AB06') OR c.now >= t.deadline_at)""").param("id", id).param("reason", reason).update() == 1;
    }

    public void notified(UUID id) {
        jdbc.sql("UPDATE rail.transfers SET notified_at = clock_timestamp() WHERE id = :id AND notified_at IS NULL")
                .param("id", id)
                .update();
    }

    /** Pending transfers whose deadline passed more than {@code graceMillis} ago: their processing was lost. */
    public List<Transfer> overdue(long graceMillis, int limit) {
        return jdbc.sql(SELECT + """
                        WHERE status = 'pending' AND deadline_at < clock_timestamp() - :grace * interval '1 millisecond'
                        ORDER BY deadline_at LIMIT :limit""")
                .param("grace", graceMillis)
                .param("limit", limit)
                .query(MAPPER)
                .list();
    }

    /** Milliseconds until the transfer's deadline by the database's clock; negative once it has passed. */
    public long millisToDeadline(UUID id) {
        return jdbc.sql(
                        "SELECT (extract(epoch FROM deadline_at - clock_timestamp()) * 1000)::bigint FROM rail.transfers WHERE id = :id")
                .param("id", id)
                .query(Long.class)
                .single();
    }
}
