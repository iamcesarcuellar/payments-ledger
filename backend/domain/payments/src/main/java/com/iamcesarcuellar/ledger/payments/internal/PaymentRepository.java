package com.iamcesarcuellar.ledger.payments.internal;

import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.payments.PaymentStatus;
import com.iamcesarcuellar.ledger.payments.StatusReason;
import java.sql.Types;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Incoming payments, in explicit SQL. Every change of a payment happens with its row locked, and the payment row
 * comes before its return's, before any hold or balance of the ledger (ADR 44).
 */
@Repository
public class PaymentRepository {

    private static final String SELECT = """
            SELECT id, organization_id, participant_id, rail_transaction_id, rail_message_id, end_to_end_id, fingerprint,
                   amount, currency, key_type, key_value, creditor_account, debtor_name, debtor_account, debtor_participant,
                   reference, wallet_id, account_id, status, reason, ordered_at, received_at, decided_at, settled_at,
                   failed_at, returned_at, entry_id, release_hold_id, available_at
            FROM payments.incoming_payments
            """;

    private static final RowMapper<IncomingPayment> MAPPER = (rs, row) -> {
        String reason = rs.getString("reason");
        return new IncomingPayment(
                rs.getObject("id", UUID.class),
                rs.getObject("organization_id", UUID.class),
                rs.getString("participant_id"),
                rs.getString("rail_transaction_id"),
                rs.getString("rail_message_id"),
                rs.getString("end_to_end_id"),
                rs.getBytes("fingerprint"),
                rs.getObject("amount", Long.class),
                rs.getString("currency"),
                rs.getString("key_type"),
                rs.getString("key_value"),
                rs.getString("creditor_account"),
                rs.getString("debtor_name"),
                rs.getString("debtor_account"),
                rs.getString("debtor_participant"),
                rs.getString("reference"),
                rs.getObject("wallet_id", UUID.class),
                rs.getObject("account_id", UUID.class),
                PaymentStatus.fromCode(rs.getString("status")),
                reason == null ? null : StatusReason.fromCode(reason),
                PaymentsSql.instant(rs, "ordered_at"),
                PaymentsSql.instant(rs, "received_at"),
                PaymentsSql.instant(rs, "decided_at"),
                PaymentsSql.instant(rs, "settled_at"),
                PaymentsSql.instant(rs, "failed_at"),
                PaymentsSql.instant(rs, "returned_at"),
                rs.getObject("entry_id", UUID.class),
                rs.getObject("release_hold_id", UUID.class),
                PaymentsSql.instant(rs, "available_at"));
    };

    private final JdbcClient jdbc;

    public PaymentRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<IncomingPayment> find(UUID organizationId, UUID paymentId) {
        return jdbc.sql(SELECT + "WHERE organization_id = :organizationId AND id = :id")
                .param("organizationId", organizationId)
                .param("id", paymentId)
                .query(MAPPER)
                .optional();
    }

    public Optional<IncomingPayment> lock(UUID organizationId, UUID paymentId) {
        return jdbc.sql(SELECT + "WHERE organization_id = :organizationId AND id = :id FOR UPDATE")
                .param("organizationId", organizationId)
                .param("id", paymentId)
                .query(MAPPER)
                .optional();
    }

    public Optional<IncomingPayment> findByTransaction(UUID organizationId, String transactionId) {
        return jdbc.sql(SELECT + "WHERE organization_id = :organizationId AND rail_transaction_id = :transactionId")
                .param("organizationId", organizationId)
                .param("transactionId", transactionId)
                .query(MAPPER)
                .optional();
    }

    public Optional<IncomingPayment> lockByTransaction(UUID organizationId, String transactionId) {
        return jdbc.sql(SELECT
                        + "WHERE organization_id = :organizationId AND rail_transaction_id = :transactionId FOR UPDATE")
                .param("organizationId", organizationId)
                .param("transactionId", transactionId)
                .query(MAPPER)
                .optional();
    }

    /**
     * Inserts the payment as received; false when the rail's transaction is there already. A copy of the same
     * order arriving at the same moment waits here, on the unique index, until the first one commits.
     */
    public boolean insertReceived(IncomingPayment payment) {
        return jdbc.sql("""
                        INSERT INTO payments.incoming_payments (id, organization_id, participant_id, rail_transaction_id,
                            rail_message_id, end_to_end_id, fingerprint, amount, currency, key_type, key_value, creditor_account,
                            debtor_name, debtor_account, debtor_participant, reference, wallet_id, account_id, status,
                            ordered_at, received_at)
                        VALUES (:id, :organizationId, :participantId, :transactionId, :messageId, :endToEndId, :fingerprint,
                            :amount, :currency, :keyType, :keyValue, :creditorAccount, :debtorName, :debtorAccount,
                            :debtorParticipant, :reference, :walletId, :accountId, 'received', :orderedAt, :receivedAt)
                        ON CONFLICT (organization_id, rail_transaction_id) DO NOTHING""")
                        .param("id", payment.id())
                        .param("organizationId", payment.organizationId())
                        .param("participantId", payment.participantId())
                        .param("transactionId", payment.railTransactionId())
                        .param("messageId", payment.railMessageId())
                        .param("endToEndId", payment.endToEndId())
                        .param("fingerprint", payment.fingerprint())
                        .param("amount", payment.amount(), Types.BIGINT)
                        .param("currency", payment.currency())
                        .param("keyType", payment.keyType())
                        .param("keyValue", payment.keyValue())
                        .param("creditorAccount", payment.creditorAccount(), Types.VARCHAR)
                        .param("debtorName", payment.debtorName())
                        .param("debtorAccount", payment.debtorAccount(), Types.VARCHAR)
                        .param("debtorParticipant", payment.debtorParticipant())
                        .param("reference", payment.reference(), Types.VARCHAR)
                        .param("walletId", payment.walletId(), Types.OTHER)
                        .param("accountId", payment.accountId(), Types.OTHER)
                        .param("orderedAt", PaymentsSql.timestamp(payment.orderedAt()), Types.TIMESTAMP_WITH_TIMEZONE)
                        .param("receivedAt", PaymentsSql.timestamp(payment.receivedAt()))
                        .update()
                == 1;
    }

    /** Accepted, or rejected with its reason: the decision taken in the transaction that received the payment. */
    public void decide(UUID paymentId, StatusReason rejection, Instant now) {
        jdbc.sql("""
                        UPDATE payments.incoming_payments SET status = :status, reason = :reason, decided_at = :now
                        WHERE id = :id AND status = 'received'""")
                .param("id", paymentId)
                .param("status", rejection == null ? PaymentStatus.ACCEPTED.code() : PaymentStatus.REJECTED.code())
                .param("reason", rejection == null ? null : rejection.code(), Types.VARCHAR)
                .param("now", PaymentsSql.timestamp(now))
                .update();
    }

    /**
     * Completed or unapplied, with the entry that recorded what the rail settled; a completed payment also with the
     * instant its net is available and the hold of its release schedule, if one keeps the net apart until then.
     */
    public void settled(
            UUID paymentId, PaymentStatus status, UUID entryId, Instant now, UUID releaseHoldId, Instant availableAt) {
        jdbc.sql("""
                        UPDATE payments.incoming_payments SET status = :status, entry_id = :entryId, settled_at = :now,
                            release_hold_id = :releaseHoldId, available_at = :availableAt
                        WHERE id = :id AND status = 'accepted'""")
                .param("id", paymentId)
                .param("status", status.code())
                .param("entryId", entryId)
                .param("now", PaymentsSql.timestamp(now))
                .param("releaseHoldId", releaseHoldId, Types.OTHER)
                .param("availableAt", PaymentsSql.timestamp(availableAt), Types.TIMESTAMP_WITH_TIMEZONE)
                .update();
    }

    public void failed(UUID paymentId, StatusReason reason, Instant now) {
        jdbc.sql("""
                        UPDATE payments.incoming_payments SET status = 'failed', reason = :reason, failed_at = :now
                        WHERE id = :id AND status = 'accepted'""")
                .param("id", paymentId)
                .param("reason", reason.code())
                .param("now", PaymentsSql.timestamp(now))
                .update();
    }

    public void returned(UUID paymentId, Instant now) {
        jdbc.sql("""
                        UPDATE payments.incoming_payments SET status = 'returned', returned_at = :now
                        WHERE id = :id AND status IN ('completed', 'unapplied')""")
                .param("id", paymentId)
                .param("now", PaymentsSql.timestamp(now))
                .update();
    }

    /**
     * One page of payments, newest first, after the payment {@code after} (when given). Identifiers are
     * time-ordered (UUID version 7) and carry the instant the payment was received, so a date range is a range
     * of identifiers.
     */
    public List<IncomingPayment> page(UUID organizationId, PaymentFilter filter, UUID after, int limit) {
        StringBuilder sql = new StringBuilder(SELECT).append("WHERE organization_id = :organizationId");
        Map<String, Object> params = new HashMap<>();
        params.put("organizationId", organizationId);
        if (filter.status() != null) {
            sql.append(" AND status = :status");
            params.put("status", filter.status().code());
        }
        if (filter.walletId() != null) {
            sql.append(" AND wallet_id = :walletId");
            params.put("walletId", filter.walletId());
        }
        if (filter.from() != null) {
            sql.append(" AND id >= :fromId");
            params.put("fromId", Ids.lowestAt(filter.from()));
        }
        if (filter.to() != null) {
            sql.append(" AND id < :toId");
            params.put("toId", Ids.lowestAt(filter.to()));
        }
        if (after != null) {
            sql.append(" AND id < :after");
            params.put("after", after);
        }
        sql.append(" ORDER BY id DESC LIMIT :limit");
        params.put("limit", limit);
        return jdbc.sql(sql.toString()).params(params).query(MAPPER).list();
    }

    /** Accepted payments decided before {@code before}, oldest first: those whose confirmation did not arrive. */
    public List<IncomingPayment> awaiting(Instant before, int limit) {
        return jdbc.sql(SELECT + "WHERE status = 'accepted' AND decided_at < :before ORDER BY decided_at LIMIT :limit")
                .param("before", PaymentsSql.timestamp(before))
                .param("limit", limit)
                .query(MAPPER)
                .list();
    }

    /** How many accepted payments wait for their confirmation, and since when the oldest. */
    public Awaiting awaitingSummary() {
        return jdbc.sql("""
                        SELECT count(*) AS waiting, min(decided_at) AS oldest
                        FROM payments.incoming_payments WHERE status = 'accepted'""")
                .query((rs, row) -> new Awaiting(rs.getLong("waiting"), PaymentsSql.instant(rs, "oldest")))
                .single();
    }

    /** Accepted payments that wait for the rail, counted, and the instant the oldest was accepted. */
    public record Awaiting(long count, Instant oldest) {}
}
