package com.iamcesarcuellar.ledger.payments.internal;

import com.iamcesarcuellar.ledger.payments.PaymentStatus;
import com.iamcesarcuellar.ledger.payments.ReturnReason;
import com.iamcesarcuellar.ledger.payments.ReturnStatus;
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

/** Returns of incoming payments, in explicit SQL. A return's row is locked after its payment's (ADR 44). */
@Repository
public class ReturnRepository {

    private static final String COLUMNS_AND_TABLE = """
            id, organization_id, payment_id, from_status, amount, currency, reason, status, rejection_reason,
                   rail_message_id, request_key, requested_by, requested_at, resolved_at, hold_id, entry_id,
                   charges_amount, charges_entry_id
            FROM payments.payment_returns
            """;
    private static final String SELECT = "SELECT " + COLUMNS_AND_TABLE;
    private static final String NEWEST_FIRST = "SELECT DISTINCT ON (payment_id) " + COLUMNS_AND_TABLE
            + "WHERE payment_id IN (:ids) ORDER BY payment_id, id DESC";

    private static final RowMapper<PaymentReturn> MAPPER = (rs, row) -> {
        String rejection = rs.getString("rejection_reason");
        return new PaymentReturn(
                rs.getObject("id", UUID.class),
                rs.getObject("organization_id", UUID.class),
                rs.getObject("payment_id", UUID.class),
                PaymentStatus.fromCode(rs.getString("from_status")),
                rs.getLong("amount"),
                rs.getString("currency"),
                ReturnReason.fromCode(rs.getString("reason")),
                ReturnStatus.fromCode(rs.getString("status")),
                rejection == null ? null : StatusReason.fromCode(rejection),
                rs.getString("rail_message_id"),
                rs.getString("request_key"),
                rs.getObject("requested_by", UUID.class),
                PaymentsSql.instant(rs, "requested_at"),
                PaymentsSql.instant(rs, "resolved_at"),
                rs.getObject("hold_id", UUID.class),
                rs.getObject("entry_id", UUID.class),
                rs.getLong("charges_amount"),
                rs.getObject("charges_entry_id", UUID.class));
    };

    private final JdbcClient jdbc;

    public ReturnRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** The payment's pending or completed return, if any: at most one exists. */
    public Optional<PaymentReturn> live(UUID paymentId) {
        return jdbc.sql(SELECT + "WHERE payment_id = :paymentId AND status IN ('pending', 'completed')")
                .param("paymentId", paymentId)
                .query(MAPPER)
                .optional();
    }

    /** The newest return of each of these payments: the live one, or the last one rejected. */
    public Map<UUID, PaymentReturn> latest(Collection<UUID> paymentIds) {
        Map<UUID, PaymentReturn> found = new HashMap<>();
        if (paymentIds.isEmpty()) {
            return found;
        }
        for (PaymentReturn paymentReturn : jdbc.sql(NEWEST_FIRST)
                .param("ids", List.copyOf(paymentIds))
                .query(MAPPER)
                .list()) {
            found.put(paymentReturn.paymentId(), paymentReturn);
        }
        return found;
    }

    public Optional<PaymentReturn> find(UUID returnId) {
        return jdbc.sql(SELECT + "WHERE id = :id")
                .param("id", returnId)
                .query(MAPPER)
                .optional();
    }

    public Optional<PaymentReturn> lock(UUID returnId) {
        return jdbc.sql(SELECT + "WHERE id = :id FOR UPDATE")
                .param("id", returnId)
                .query(MAPPER)
                .optional();
    }

    public void insert(PaymentReturn paymentReturn) {
        jdbc.sql("""
                        INSERT INTO payments.payment_returns (id, organization_id, payment_id, from_status, amount, currency,
                            reason, status, rail_message_id, request_key, requested_by, requested_at, hold_id, charges_amount)
                        VALUES (:id, :organizationId, :paymentId, :fromStatus, :amount, :currency, :reason, 'pending',
                            :messageId, :requestKey, :requestedBy, :requestedAt, :holdId, :chargesAmount)""")
                .param("id", paymentReturn.id())
                .param("organizationId", paymentReturn.organizationId())
                .param("paymentId", paymentReturn.paymentId())
                .param("fromStatus", paymentReturn.fromStatus().code())
                .param("amount", paymentReturn.amount())
                .param("currency", paymentReturn.currency())
                .param("reason", paymentReturn.reason().code())
                .param("messageId", paymentReturn.railMessageId())
                .param("requestKey", paymentReturn.requestKey(), Types.VARCHAR)
                .param("requestedBy", paymentReturn.requestedBy())
                .param("requestedAt", PaymentsSql.timestamp(paymentReturn.requestedAt()))
                .param("holdId", paymentReturn.holdId(), Types.OTHER)
                .param("chargesAmount", paymentReturn.chargesAmount())
                .update();
    }

    /**
     * Completed: {@code entryId} took the money back from where it waited (the capture of the wallet's hold, or the
     * entry from 2600), empty when the wallet's net was zero; {@code chargesEntryId} gave back what the organization
     * charged, empty when it charged nothing.
     */
    public void completed(UUID returnId, UUID entryId, UUID chargesEntryId, Instant now) {
        jdbc.sql("""
                        UPDATE payments.payment_returns
                        SET status = 'completed', entry_id = :entryId, charges_entry_id = :chargesEntryId, resolved_at = :now
                        WHERE id = :id AND status = 'pending'""")
                .param("id", returnId)
                .param("entryId", entryId, Types.OTHER)
                .param("chargesEntryId", chargesEntryId, Types.OTHER)
                .param("now", PaymentsSql.timestamp(now))
                .update();
    }

    public void rejected(UUID returnId, StatusReason reason, Instant now) {
        jdbc.sql("""
                        UPDATE payments.payment_returns SET status = 'rejected', rejection_reason = :reason, resolved_at = :now
                        WHERE id = :id AND status = 'pending'""")
                .param("id", returnId)
                .param("reason", reason.code())
                .param("now", PaymentsSql.timestamp(now))
                .update();
    }

    /** Returns asked for before {@code before} and still waiting for the rail, oldest first. */
    public List<PaymentReturn> pending(Instant before, int limit) {
        return jdbc.sql(SELECT
                        + "WHERE status = 'pending' AND requested_at < :before ORDER BY requested_at LIMIT :limit")
                .param("before", PaymentsSql.timestamp(before))
                .param("limit", limit)
                .query(MAPPER)
                .list();
    }
}
