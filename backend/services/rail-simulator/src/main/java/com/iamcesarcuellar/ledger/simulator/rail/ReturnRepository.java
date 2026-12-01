package com.iamcesarcuellar.ledger.simulator.rail;

import java.sql.Array;
import java.sql.Types;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Returns, written once when the rail decides them. */
@Repository
public class ReturnRepository {

    private static final String SELECT = """
            SELECT id, transfer_id, participant_id, message_id, return_id, original_tx_id, fingerprint, amount, currency,
                   reason, status, rejection_reason, faults, received_at
            FROM rail.returns
            """;

    private static final RowMapper<RailReturn> MAPPER = (rs, row) -> {
        Array faults = rs.getArray("faults");
        return new RailReturn(
                rs.getObject("id", UUID.class),
                rs.getObject("transfer_id", UUID.class),
                rs.getString("participant_id"),
                rs.getString("message_id"),
                rs.getString("return_id"),
                rs.getString("original_tx_id"),
                rs.getBytes("fingerprint"),
                rs.getLong("amount"),
                rs.getString("currency"),
                rs.getString("reason"),
                rs.getString("status"),
                rs.getString("rejection_reason"),
                faults == null ? List.of() : Arrays.asList((String[]) faults.getArray()),
                Sql.instant(rs, "received_at"));
    };

    private final JdbcClient jdbc;

    public ReturnRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<RailReturn> byMessage(String participantId, String messageId) {
        return jdbc.sql(SELECT + "WHERE participant_id = :participant AND message_id = :message")
                .param("participant", participantId)
                .param("message", messageId)
                .query(MAPPER)
                .optional();
    }

    /** What the settled returns of a transfer add up to: none, part of it, or all of it. */
    public long settledAmount(UUID transferId) {
        return jdbc.sql(
                        "SELECT coalesce(sum(amount), 0) FROM rail.returns WHERE transfer_id = :id AND status = 'settled'")
                .param("id", transferId)
                .query(Long.class)
                .single();
    }

    public List<RailReturn> latest(int limit) {
        return jdbc.sql(SELECT + "ORDER BY received_at DESC, id DESC LIMIT :limit")
                .param("limit", limit)
                .query(MAPPER)
                .list();
    }

    public void insert(RailReturn decided) {
        jdbc.sql("""
                        INSERT INTO rail.returns (id, transfer_id, participant_id, message_id, return_id, original_tx_id,
                            fingerprint, amount, currency, reason, status, rejection_reason, faults, received_at)
                        VALUES (:id, :transfer, :participant, :message, :returnId, :originalTx, :fingerprint, :amount, :currency,
                            :reason, :status, :rejection, CAST(:faults AS text[]), clock_timestamp())""")
                .param("id", decided.id())
                .param("transfer", decided.transferId(), Types.OTHER)
                .param("participant", decided.participantId())
                .param("message", decided.messageId())
                .param("returnId", decided.returnId() == null ? "" : decided.returnId())
                .param("originalTx", decided.originalTransactionId() == null ? "" : decided.originalTransactionId())
                .param("fingerprint", decided.fingerprint())
                .param("amount", decided.amount())
                .param("currency", decided.currency() == null ? "" : decided.currency())
                .param("reason", decided.reason(), Types.VARCHAR)
                .param("status", decided.status())
                .param("rejection", decided.rejectionReason(), Types.VARCHAR)
                .param("faults", "{" + String.join(",", decided.faults()) + "}")
                .update();
    }
}
