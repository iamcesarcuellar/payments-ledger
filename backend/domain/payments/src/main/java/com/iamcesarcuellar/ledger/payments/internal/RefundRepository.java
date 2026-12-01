package com.iamcesarcuellar.ledger.payments.internal;

import com.iamcesarcuellar.ledger.payments.RefundReason;
import com.iamcesarcuellar.ledger.payments.RefundStatus;
import com.iamcesarcuellar.ledger.payments.StatusReason;
import java.sql.Types;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Refunds of incoming payments, in explicit SQL. A refund's row is locked after its payment's (ADR 66). */
@Repository
public class RefundRepository {

    private static final String SELECT = """
            SELECT id, organization_id, payment_id, amount, currency, reason, status, rejection_reason, rail_message_id,
                   request_key, requested_by, requested_at, resolved_at, hold_id, entry_id
            FROM payments.payment_refunds
            """;

    private static final RowMapper<PaymentRefund> MAPPER = (rs, row) -> {
        String rejection = rs.getString("rejection_reason");
        return new PaymentRefund(
                rs.getObject("id", UUID.class),
                rs.getObject("organization_id", UUID.class),
                rs.getObject("payment_id", UUID.class),
                rs.getLong("amount"),
                rs.getString("currency"),
                RefundReason.fromCode(rs.getString("reason")),
                RefundStatus.fromCode(rs.getString("status")),
                rejection == null ? null : StatusReason.fromCode(rejection),
                rs.getString("rail_message_id"),
                rs.getString("request_key"),
                rs.getObject("requested_by", UUID.class),
                PaymentsSql.instant(rs, "requested_at"),
                PaymentsSql.instant(rs, "resolved_at"),
                rs.getObject("hold_id", UUID.class),
                rs.getObject("entry_id", UUID.class));
    };

    /** What a payment has refunded (completed) and what is being refunded (pending), in minor units. */
    public record Totals(long completed, long pending) {

        public static final Totals NONE = new Totals(0, 0);

        public long live() {
            return completed + pending;
        }
    }

    private final JdbcClient jdbc;

    public RefundRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<PaymentRefund> find(UUID refundId) {
        return jdbc.sql(SELECT + "WHERE id = :id")
                .param("id", refundId)
                .query(MAPPER)
                .optional();
    }

    public Optional<PaymentRefund> lock(UUID refundId) {
        return jdbc.sql(SELECT + "WHERE id = :id FOR UPDATE")
                .param("id", refundId)
                .query(MAPPER)
                .optional();
    }

    /** The refund a request with that Idempotency-Key wrote for the payment, if any. */
    public Optional<PaymentRefund> byRequestKey(UUID paymentId, String requestKey) {
        return jdbc.sql(SELECT + "WHERE payment_id = :paymentId AND request_key = :requestKey ORDER BY id LIMIT 1")
                .param("paymentId", paymentId)
                .param("requestKey", requestKey)
                .query(MAPPER)
                .optional();
    }

    /** The payment's refunds, oldest first. */
    public List<PaymentRefund> ofPayment(UUID paymentId) {
        return jdbc.sql(SELECT + "WHERE payment_id = :paymentId ORDER BY id")
                .param("paymentId", paymentId)
                .query(MAPPER)
                .list();
    }

    /** What each of these payments refunded and is refunding. */
    public Map<UUID, Totals> totals(Collection<UUID> paymentIds) {
        Map<UUID, Totals> found = new HashMap<>();
        if (paymentIds.isEmpty()) {
            return found;
        }
        jdbc.sql("""
                        SELECT payment_id,
                               coalesce(sum(amount) FILTER (WHERE status = 'completed'), 0) AS completed,
                               coalesce(sum(amount) FILTER (WHERE status = 'pending'), 0) AS pending
                        FROM payments.payment_refunds WHERE payment_id IN (:ids) GROUP BY payment_id""")
                .param("ids", List.copyOf(paymentIds))
                .query((rs, row) -> found.put(
                        rs.getObject("payment_id", UUID.class),
                        new Totals(rs.getLong("completed"), rs.getLong("pending"))))
                .list();
        return found;
    }

    public void insert(PaymentRefund refund) {
        jdbc.sql("""
                        INSERT INTO payments.payment_refunds (id, organization_id, payment_id, amount, currency, reason, status,
                            rail_message_id, request_key, requested_by, requested_at, hold_id)
                        VALUES (:id, :organizationId, :paymentId, :amount, :currency, :reason, 'pending', :messageId,
                            :requestKey, :requestedBy, :requestedAt, :holdId)""")
                .param("id", refund.id())
                .param("organizationId", refund.organizationId())
                .param("paymentId", refund.paymentId())
                .param("amount", refund.amount())
                .param("currency", refund.currency())
                .param("reason", refund.reason().code())
                .param("messageId", refund.railMessageId())
                .param("requestKey", refund.requestKey(), Types.VARCHAR)
                .param("requestedBy", refund.requestedBy())
                .param("requestedAt", PaymentsSql.timestamp(refund.requestedAt()))
                .param("holdId", refund.holdId())
                .update();
    }

    public void completed(UUID refundId, UUID entryId, Instant now) {
        jdbc.sql("""
                        UPDATE payments.payment_refunds SET status = 'completed', entry_id = :entryId, resolved_at = :now
                        WHERE id = :id AND status = 'pending'""")
                .param("id", refundId)
                .param("entryId", entryId)
                .param("now", PaymentsSql.timestamp(now))
                .update();
    }

    public void rejected(UUID refundId, StatusReason reason, Instant now) {
        jdbc.sql("""
                        UPDATE payments.payment_refunds SET status = 'rejected', rejection_reason = :reason, resolved_at = :now
                        WHERE id = :id AND status = 'pending'""")
                .param("id", refundId)
                .param("reason", reason.code())
                .param("now", PaymentsSql.timestamp(now))
                .update();
    }

    /** Refunds asked for before {@code before} and still waiting for the rail, oldest first. */
    public List<PaymentRefund> pending(Instant before, int limit) {
        return jdbc.sql(SELECT
                        + "WHERE status = 'pending' AND requested_at < :before ORDER BY requested_at LIMIT :limit")
                .param("before", PaymentsSql.timestamp(before))
                .param("limit", limit)
                .query(MAPPER)
                .list();
    }
}
