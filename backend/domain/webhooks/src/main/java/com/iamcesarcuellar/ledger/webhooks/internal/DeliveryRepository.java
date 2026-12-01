package com.iamcesarcuellar.ledger.webhooks.internal;

import static com.iamcesarcuellar.ledger.webhooks.internal.EndpointRepository.instant;
import static com.iamcesarcuellar.ledger.webhooks.internal.EndpointRepository.timestamp;

import com.iamcesarcuellar.ledger.webhooks.DeliveryStatus;
import com.iamcesarcuellar.ledger.webhooks.internal.Delivery.Attempt;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Deliveries and their attempts, in explicit SQL. A delivery is written once per destination and event; the sender takes
 * due deliveries with {@code FOR UPDATE SKIP LOCKED} and keeps them out of other senders' reach for a lease while it
 * sends them, outside any transaction; every attempt is written once, after it ends.
 */
@Repository
public class DeliveryRepository {

    private static final String COLUMNS = """
            id, organization_id, endpoint_id, event_id, event_type, event_occurred_at, message, traceparent, status, attempts,
            next_attempt_at, last_attempt_at, delivered_at, failed_at, resend_requested_at, resend_requested_by, created_at""";

    /** A delivery taken by the sender, with where it goes and the secret that signs it. */
    public record Due(Delivery delivery, String url, String secret) {}

    private final JdbcClient jdbc;

    public DeliveryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Writes the delivery unless the destination has one of this event already; true when it was written. */
    boolean insert(Delivery delivery) {
        return jdbc.sql("""
                        INSERT INTO webhooks.deliveries (id, organization_id, endpoint_id, event_id, event_type,
                            event_occurred_at, message, traceparent, status, next_attempt_at, created_at)
                        VALUES (:id, :organizationId, :endpointId, :eventId, :eventType, :occurredAt, :message, :traceparent,
                            'pending', :createdAt, :createdAt)
                        ON CONFLICT (endpoint_id, event_id) DO NOTHING""")
                        .param("id", delivery.id())
                        .param("organizationId", delivery.organizationId())
                        .param("endpointId", delivery.endpointId())
                        .param("eventId", delivery.eventId())
                        .param("eventType", delivery.eventType())
                        .param("occurredAt", timestamp(delivery.eventOccurredAt()))
                        .param("message", delivery.message())
                        .param("traceparent", delivery.traceparent(), Types.VARCHAR)
                        .param("createdAt", timestamp(delivery.createdAt()))
                        .update()
                == 1;
    }

    /** The destination's deliveries, newest first, after {@code after} when given, of one status when given. */
    List<Delivery> page(UUID organizationId, UUID endpointId, DeliveryStatus status, UUID after, int limit) {
        StringBuilder sql = new StringBuilder("SELECT " + COLUMNS + " FROM webhooks.deliveries")
                .append(" WHERE organization_id = :organizationId AND endpoint_id = :endpointId");
        Map<String, Object> params = new HashMap<>();
        params.put("organizationId", organizationId);
        params.put("endpointId", endpointId);
        if (status != null) {
            sql.append(" AND status = :status");
            params.put("status", status.code());
        }
        if (after != null) {
            sql.append(" AND id < :after");
            params.put("after", after);
        }
        sql.append(" ORDER BY id DESC LIMIT :limit");
        params.put("limit", limit);
        return jdbc.sql(sql.toString())
                .params(params)
                .query((rs, row) -> read(rs))
                .list();
    }

    Optional<Delivery> find(UUID organizationId, UUID endpointId, UUID deliveryId) {
        return jdbc.sql("SELECT " + COLUMNS + """
                         FROM webhooks.deliveries
                        WHERE organization_id = :organizationId AND endpoint_id = :endpointId AND id = :id""")
                .param("organizationId", organizationId)
                .param("endpointId", endpointId)
                .param("id", deliveryId)
                .query((rs, row) -> read(rs))
                .optional();
    }

    /** Locks the delivery, after its destination's row (ADR 84). */
    Optional<Delivery> lock(UUID deliveryId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM webhooks.deliveries WHERE id = :id FOR UPDATE")
                .param("id", deliveryId)
                .query((rs, row) -> read(rs))
                .optional();
    }

    List<Attempt> attempts(UUID deliveryId) {
        return jdbc.sql("""
                        SELECT number, started_at, duration_ms, status_code, outcome, error, manual FROM webhooks.attempts
                        WHERE delivery_id = :deliveryId ORDER BY number""")
                .param("deliveryId", deliveryId)
                .query((rs, row) -> new Attempt(
                        rs.getInt("number"),
                        instant(rs, "started_at"),
                        rs.getInt("duration_ms"),
                        (Integer) rs.getObject("status_code"),
                        rs.getString("outcome"),
                        rs.getString("error"),
                        rs.getBoolean("manual")))
                .list();
    }

    /**
     * Takes up to {@code limit} pending deliveries whose attempt is due, of active destinations, oldest due first,
     * skipping those another sender holds, and moves their next attempt to the end of a lease: if the sender dies while
     * it sends them, they become due again then.
     */
    List<Due> claimDue(Instant now, Instant leaseUntil, int limit) {
        return jdbc.sql("UPDATE webhooks.deliveries d SET next_attempt_at = :leaseUntil" + """
                         FROM webhooks.endpoints e, (
                            SELECT d2.id FROM webhooks.deliveries d2
                            JOIN webhooks.endpoints e2 ON e2.id = d2.endpoint_id
                            WHERE d2.status = 'pending' AND d2.next_attempt_at <= :now AND e2.status = 'active'
                            ORDER BY d2.next_attempt_at
                            LIMIT :limit
                            FOR UPDATE OF d2 SKIP LOCKED) due
                        WHERE d.id = due.id AND e.id = d.endpoint_id
                        RETURNING d.id, d.organization_id, d.endpoint_id, d.event_id, d.event_type, d.event_occurred_at,
                            d.message, d.traceparent, d.status, d.attempts, d.next_attempt_at, d.last_attempt_at,
                            d.delivered_at, d.failed_at, d.resend_requested_at, d.resend_requested_by, d.created_at,
                            e.url, e.secret""")
                .param("now", timestamp(now))
                .param("leaseUntil", timestamp(leaseUntil))
                .param("limit", limit)
                .query((rs, row) -> new Due(read(rs), rs.getString("url"), rs.getString("secret")))
                .list();
    }

    void recordAttempt(UUID deliveryId, Attempt attempt) {
        jdbc.sql("""
                        INSERT INTO webhooks.attempts (delivery_id, number, started_at, duration_ms, status_code, outcome, error,
                            manual)
                        VALUES (:deliveryId, :number, :startedAt, :durationMs, :statusCode, :outcome, :error, :manual)""")
                .param("deliveryId", deliveryId)
                .param("number", attempt.number())
                .param("startedAt", timestamp(attempt.startedAt()))
                .param("durationMs", attempt.durationMs())
                .param("statusCode", attempt.statusCode(), Types.INTEGER)
                .param("outcome", attempt.outcome())
                .param("error", attempt.error(), Types.VARCHAR)
                .param("manual", attempt.manual())
                .update();
    }

    /** After an attempt: delivered, pending until {@code nextAttemptAt}, or failed, as {@code status} says. */
    void afterAttempt(UUID deliveryId, DeliveryStatus status, int attempts, Instant at, Instant nextAttemptAt) {
        jdbc.sql("""
                        UPDATE webhooks.deliveries
                        SET status = :status, attempts = :attempts, last_attempt_at = :at,
                            next_attempt_at = :nextAttemptAt,
                            delivered_at = CASE WHEN :status = 'delivered' THEN :at ELSE delivered_at END,
                            failed_at = CASE WHEN :status = 'failed' THEN :at ELSE failed_at END,
                            resend_requested_at = NULL, resend_requested_by = NULL
                        WHERE id = :id""")
                .param("id", deliveryId)
                .param("status", status.code())
                .param("attempts", attempts)
                .param("at", timestamp(at))
                .param("nextAttemptAt", timestamp(nextAttemptAt), Types.TIMESTAMP_WITH_TIMEZONE)
                .update();
    }

    /**
     * Records an attempt of a locked delivery whose resend was asked for while the attempt was out: it stays pending, due
     * at the instant the resend was asked for, with the request kept, so that the attempt asked for by hand comes next.
     */
    void afterAttemptWithResendWaiting(UUID deliveryId, int attempts, Instant at, boolean delivered) {
        jdbc.sql("""
                        UPDATE webhooks.deliveries
                        SET attempts = :attempts, last_attempt_at = :at,
                            delivered_at = CASE WHEN :delivered THEN :at ELSE delivered_at END
                        WHERE id = :id AND status = 'pending' AND resend_requested_at IS NOT NULL""")
                .param("id", deliveryId)
                .param("attempts", attempts)
                .param("at", timestamp(at))
                .param("delivered", delivered)
                .update();
    }

    /** Ends failed every pending delivery of a locked destination that is being disabled. */
    int failPending(UUID endpointId, Instant at) {
        return jdbc.sql("""
                        UPDATE webhooks.deliveries SET status = 'failed', failed_at = :at, next_attempt_at = NULL,
                            resend_requested_at = NULL, resend_requested_by = NULL
                        WHERE endpoint_id = :endpointId AND status = 'pending'""")
                .param("endpointId", endpointId)
                .param("at", timestamp(at))
                .update();
    }

    /** Asks for one attempt now, by hand, of a locked delivery. */
    void requestResend(UUID deliveryId, UUID by, Instant at) {
        jdbc.sql("""
                        UPDATE webhooks.deliveries SET status = 'pending', next_attempt_at = :at, resend_requested_at = :at,
                            resend_requested_by = :by
                        WHERE id = :id""")
                .param("id", deliveryId)
                .param("by", by)
                .param("at", timestamp(at))
                .update();
    }

    /** How many deliveries wait for an attempt, over every destination: for the sender's gauge. */
    long pendingCount() {
        return jdbc.sql("SELECT count(*) FROM webhooks.deliveries WHERE status = 'pending'")
                .query(Long.class)
                .single();
    }

    private static Delivery read(ResultSet rs) throws SQLException {
        return new Delivery(
                rs.getObject("id", UUID.class),
                rs.getObject("organization_id", UUID.class),
                rs.getObject("endpoint_id", UUID.class),
                rs.getObject("event_id", UUID.class),
                rs.getString("event_type"),
                instant(rs, "event_occurred_at"),
                rs.getString("message"),
                rs.getString("traceparent"),
                DeliveryStatus.fromCode(rs.getString("status")),
                rs.getInt("attempts"),
                instant(rs, "next_attempt_at"),
                instant(rs, "last_attempt_at"),
                instant(rs, "delivered_at"),
                instant(rs, "failed_at"),
                instant(rs, "resend_requested_at"),
                rs.getObject("resend_requested_by", UUID.class),
                instant(rs, "created_at"));
    }
}
