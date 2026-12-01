package com.iamcesarcuellar.ledger.simulator.receiver;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The receivers and what they received, in the simulator's receiver schema. */
@Repository
public class ReceiverRepository {

    /** A receiver as it is kept, its secret included: only the receiver itself reads that. */
    public record Receiver(
            String name,
            String secret,
            Instant secretUpdatedAt,
            int failNext,
            int slowNext,
            int slowSeconds,
            long received,
            Instant createdAt) {}

    /** One delivery a receiver got. */
    public record Received(
            UUID id,
            String receiver,
            String eventId,
            String eventType,
            String timestamp,
            String signature,
            Boolean signatureValid,
            int answeredStatus,
            int delayedMs,
            Instant receivedAt,
            String body) {}

    /** The faults a delivery takes: whether to answer 500 and how long to wait first. */
    public record Taken(boolean fail, int delaySeconds) {}

    private static final String SELECT = """
            SELECT r.name, r.secret, r.secret_updated_at, r.fail_next, r.slow_next, r.slow_seconds, r.created_at,
                   (SELECT count(*) FROM receiver.received x WHERE x.receiver = r.name) AS received
            FROM receiver.receivers r
            """;

    private final JdbcClient jdbc;

    public ReceiverRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Receiver> all() {
        return jdbc.sql(SELECT + "ORDER BY r.name")
                .query((rs, row) -> receiver(rs))
                .list();
    }

    public Optional<Receiver> find(String name) {
        return jdbc.sql(SELECT + "WHERE r.name = :name")
                .param("name", name)
                .query((rs, row) -> receiver(rs))
                .optional();
    }

    /** Creates the receiver with this secret, or gives it this secret. */
    public void secret(String name, String secret, Instant now) {
        jdbc.sql("""
                        INSERT INTO receiver.receivers (name, secret, secret_updated_at, created_at)
                        VALUES (:name, :secret, :now, :now)
                        ON CONFLICT (name) DO UPDATE SET secret = EXCLUDED.secret, secret_updated_at = EXCLUDED.secret_updated_at""")
                .param("name", name)
                .param("secret", secret)
                .param("now", timestamp(now))
                .update();
    }

    public void faults(String name, int failNext, int slowNext, int slowSeconds) {
        jdbc.sql("""
                        UPDATE receiver.receivers SET fail_next = :failNext, slow_next = :slowNext, slow_seconds = :slowSeconds
                        WHERE name = :name""")
                .param("name", name)
                .param("failNext", failNext)
                .param("slowNext", slowNext)
                .param("slowSeconds", slowSeconds)
                .update();
    }

    /**
     * Takes the faults for one delivery: each fault that is on is counted down by one, under the receiver's row lock, so
     * that two deliveries at once never take the same one.
     */
    public Taken take(String name) {
        return jdbc.sql("""
                        WITH previous AS (
                            SELECT name, fail_next, slow_next, slow_seconds FROM receiver.receivers WHERE name = :name
                            FOR UPDATE)
                        UPDATE receiver.receivers r
                        SET fail_next = greatest(b.fail_next - 1, 0), slow_next = greatest(b.slow_next - 1, 0)
                        FROM previous b
                        WHERE r.name = b.name
                        RETURNING b.fail_next > 0 AS fail, CASE WHEN b.slow_next > 0 THEN b.slow_seconds ELSE 0 END AS delay""")
                .param("name", name)
                .query((rs, row) -> new Taken(rs.getBoolean("fail"), rs.getInt("delay")))
                .optional()
                .orElse(new Taken(false, 0));
    }

    public void received(Received received) {
        jdbc.sql("""
                        INSERT INTO receiver.received (id, receiver, event_id, event_type, timestamp_value, signature,
                            signature_valid, answered_status, delayed_ms, body, received_at)
                        VALUES (:id, :receiver, :eventId, :eventType, :timestamp, :signature, :valid, :status, :delayed, :body,
                            :receivedAt)""")
                .param("id", received.id())
                .param("receiver", received.receiver())
                .param("eventId", received.eventId(), Types.VARCHAR)
                .param("eventType", received.eventType(), Types.VARCHAR)
                .param("timestamp", received.timestamp(), Types.VARCHAR)
                .param("signature", received.signature(), Types.VARCHAR)
                .param("valid", received.signatureValid(), Types.BOOLEAN)
                .param("status", received.answeredStatus())
                .param("delayed", received.delayedMs())
                .param("body", received.body())
                .param("receivedAt", timestamp(received.receivedAt()))
                .update();
    }

    /** What was received, newest first, by one receiver or by all. */
    public List<Received> latest(String receiver, int limit) {
        String where = receiver == null ? "" : "WHERE receiver = :receiver ";
        JdbcClient.StatementSpec statement = jdbc.sql("""
                        SELECT id, receiver, event_id, event_type, timestamp_value, signature, signature_valid, answered_status,
                               delayed_ms, body, received_at
                        FROM receiver.received
                        """ + where + "ORDER BY received_at DESC, id DESC LIMIT :limit")
                .param("limit", limit);
        if (receiver != null) {
            statement = statement.param("receiver", receiver);
        }
        return statement
                .query((rs, row) -> new Received(
                        rs.getObject("id", UUID.class),
                        rs.getString("receiver"),
                        rs.getString("event_id"),
                        rs.getString("event_type"),
                        rs.getString("timestamp_value"),
                        rs.getString("signature"),
                        (Boolean) rs.getObject("signature_valid"),
                        rs.getInt("answered_status"),
                        rs.getInt("delayed_ms"),
                        instant(rs, "received_at"),
                        rs.getString("body")))
                .list();
    }

    private static Receiver receiver(ResultSet rs) throws SQLException {
        return new Receiver(
                rs.getString("name"),
                rs.getString("secret"),
                instant(rs, "secret_updated_at"),
                rs.getInt("fail_next"),
                rs.getInt("slow_next"),
                rs.getInt("slow_seconds"),
                rs.getLong("received"),
                instant(rs, "created_at"));
    }

    private static OffsetDateTime timestamp(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
