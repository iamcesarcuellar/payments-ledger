package com.iamcesarcuellar.ledger.payouts.internal;

import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.payouts.BankReason;
import com.iamcesarcuellar.ledger.payouts.CreditedTo;
import com.iamcesarcuellar.ledger.payouts.PayoutStatus;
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
 * Payouts, in explicit SQL. Every change of a payout happens with its row locked; a cut locks the payouts it takes in
 * identifier order, after the organization's batch counter, and no transaction moves the money of two payouts (ADR 66).
 */
@Repository
public class PayoutRepository {

    private static final String SELECT = """
            SELECT id, organization_id, wallet_id, account_id, destination_id, amount, currency, status, reason, credited_to,
                   request_key, requested_by, requested_at, batch_id, batch_position, batched_at, sent_at, paid_at,
                   rejected_at, returned_at, cancelled_at, cancelled_by, answer_message_id, return_message_id,
                   request_entry_id, cancellation_entry_id, settlement_entry_id, rejection_entry_id, return_entry_id
            FROM payouts.payouts
            """;

    private static final RowMapper<Payout> MAPPER = (rs, row) -> {
        String reason = rs.getString("reason");
        String creditedTo = rs.getString("credited_to");
        return new Payout(
                rs.getObject("id", UUID.class),
                rs.getObject("organization_id", UUID.class),
                rs.getObject("wallet_id", UUID.class),
                rs.getObject("account_id", UUID.class),
                rs.getObject("destination_id", UUID.class),
                rs.getLong("amount"),
                rs.getString("currency"),
                PayoutStatus.fromCode(rs.getString("status")),
                reason == null ? null : BankReason.fromCode(reason),
                creditedTo == null ? null : CreditedTo.fromCode(creditedTo),
                rs.getString("request_key"),
                rs.getObject("requested_by", UUID.class),
                PayoutsSql.instant(rs, "requested_at"),
                rs.getObject("batch_id", UUID.class),
                PayoutsSql.integer(rs, "batch_position"),
                PayoutsSql.instant(rs, "batched_at"),
                PayoutsSql.instant(rs, "sent_at"),
                PayoutsSql.instant(rs, "paid_at"),
                PayoutsSql.instant(rs, "rejected_at"),
                PayoutsSql.instant(rs, "returned_at"),
                PayoutsSql.instant(rs, "cancelled_at"),
                rs.getObject("cancelled_by", UUID.class),
                rs.getString("answer_message_id"),
                rs.getString("return_message_id"),
                rs.getObject("request_entry_id", UUID.class),
                rs.getObject("cancellation_entry_id", UUID.class),
                rs.getObject("settlement_entry_id", UUID.class),
                rs.getObject("rejection_entry_id", UUID.class),
                rs.getObject("return_entry_id", UUID.class));
    };

    private final JdbcClient jdbc;

    public PayoutRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Payout> find(UUID organizationId, UUID payoutId) {
        return jdbc.sql(SELECT + "WHERE organization_id = :organizationId AND id = :id")
                .param("organizationId", organizationId)
                .param("id", payoutId)
                .query(MAPPER)
                .optional();
    }

    public Optional<Payout> lock(UUID organizationId, UUID payoutId) {
        return jdbc.sql(SELECT + "WHERE organization_id = :organizationId AND id = :id FOR UPDATE")
                .param("organizationId", organizationId)
                .param("id", payoutId)
                .query(MAPPER)
                .optional();
    }

    /** The payout a request with that Idempotency-Key wrote, if any. */
    public Optional<Payout> byRequestKey(UUID organizationId, String requestKey) {
        return jdbc.sql(SELECT
                        + "WHERE organization_id = :organizationId AND request_key = :requestKey ORDER BY id LIMIT 1")
                .param("organizationId", organizationId)
                .param("requestKey", requestKey)
                .query(MAPPER)
                .optional();
    }

    public void insert(Payout payout) {
        jdbc.sql("""
                        INSERT INTO payouts.payouts (id, organization_id, wallet_id, account_id, destination_id, amount, currency,
                            status, request_key, requested_by, requested_at, request_entry_id)
                        VALUES (:id, :organizationId, :walletId, :accountId, :destinationId, :amount, :currency, 'requested',
                            :requestKey, :requestedBy, :requestedAt, :requestEntryId)""")
                .param("id", payout.id())
                .param("organizationId", payout.organizationId())
                .param("walletId", payout.walletId())
                .param("accountId", payout.accountId())
                .param("destinationId", payout.destinationId())
                .param("amount", payout.amount())
                .param("currency", payout.currency())
                .param("requestKey", payout.requestKey(), Types.VARCHAR)
                .param("requestedBy", payout.requestedBy())
                .param("requestedAt", PayoutsSql.timestamp(payout.requestedAt()))
                .param("requestEntryId", payout.requestEntryId())
                .update();
    }

    public void cancelled(UUID payoutId, UUID by, UUID entryId, CreditedTo creditedTo, Instant now) {
        jdbc.sql("""
                        UPDATE payouts.payouts SET status = 'cancelled', cancelled_at = :now, cancelled_by = :by,
                            cancellation_entry_id = :entryId, credited_to = :creditedTo
                        WHERE id = :id AND status = 'requested'""")
                .param("id", payoutId)
                .param("now", PayoutsSql.timestamp(now))
                .param("by", by)
                .param("entryId", entryId)
                .param("creditedTo", creditedTo.code())
                .update();
    }

    /**
     * The organization's payouts that wait for a batch, as one statement sees them: those whose request has committed,
     * oldest first. Nothing is locked; a cut locks them afterwards, a batch at a time.
     */
    public List<UUID> requestedIds(UUID organizationId) {
        return jdbc.sql("""
                        SELECT id FROM payouts.payouts WHERE organization_id = :organizationId AND status = 'requested'
                        ORDER BY id""")
                .param("organizationId", organizationId)
                .query(UUID.class)
                .list();
    }

    /**
     * Those of the chosen payouts that still wait for a batch, oldest first, locked: a payout being cancelled is waited
     * for and then left out, as cancelled; one another cut took is left out, as batched.
     */
    public List<Payout> lockRequested(UUID organizationId, List<UUID> chosen) {
        if (chosen.isEmpty()) {
            return List.of();
        }
        return jdbc.sql(SELECT + """
                        WHERE organization_id = :organizationId AND id IN (:ids) AND status = 'requested'
                        ORDER BY id FOR UPDATE""")
                .param("organizationId", organizationId)
                .param("ids", List.copyOf(chosen))
                .query(MAPPER)
                .list();
    }

    public void batched(UUID payoutId, UUID batchId, int position, Instant now) {
        jdbc.sql("""
                        UPDATE payouts.payouts SET status = 'batched', batch_id = :batchId, batch_position = :position,
                            batched_at = :now
                        WHERE id = :id AND status = 'requested'""")
                .param("id", payoutId)
                .param("batchId", batchId)
                .param("position", position)
                .param("now", PayoutsSql.timestamp(now))
                .update();
    }

    /** The batch's payouts in their order in the file, locked in identifier order first when {@code lock} is set. */
    public List<Payout> ofBatch(UUID batchId, boolean lock) {
        if (lock) {
            jdbc.sql("SELECT id FROM payouts.payouts WHERE batch_id = :batchId ORDER BY id FOR UPDATE")
                    .param("batchId", batchId)
                    .query(UUID.class)
                    .list();
        }
        return jdbc.sql(SELECT + "WHERE batch_id = :batchId ORDER BY batch_position")
                .param("batchId", batchId)
                .query(MAPPER)
                .list();
    }

    public void sent(UUID batchId, Instant now) {
        jdbc.sql(
                        "UPDATE payouts.payouts SET status = 'sent', sent_at = :now WHERE batch_id = :batchId AND status = 'batched'")
                .param("batchId", batchId)
                .param("now", PayoutsSql.timestamp(now))
                .update();
    }

    public void paid(UUID payoutId, UUID entryId, String messageId, Instant now) {
        jdbc.sql("""
                        UPDATE payouts.payouts SET status = 'paid', paid_at = :now, settlement_entry_id = :entryId,
                            answer_message_id = :messageId
                        WHERE id = :id AND status = 'sent'""")
                .param("id", payoutId)
                .param("now", PayoutsSql.timestamp(now))
                .param("entryId", entryId)
                .param("messageId", messageId)
                .update();
    }

    public void rejected(
            UUID payoutId, BankReason reason, UUID entryId, CreditedTo creditedTo, String messageId, Instant now) {
        jdbc.sql("""
                        UPDATE payouts.payouts SET status = 'rejected', rejected_at = :now, reason = :reason,
                            rejection_entry_id = :entryId, credited_to = :creditedTo, answer_message_id = :messageId
                        WHERE id = :id AND status = 'sent'""")
                .param("id", payoutId)
                .param("now", PayoutsSql.timestamp(now))
                .param("reason", reason.code())
                .param("entryId", entryId)
                .param("creditedTo", creditedTo.code())
                .param("messageId", messageId)
                .update();
    }

    public void returned(
            UUID payoutId, BankReason reason, UUID entryId, CreditedTo creditedTo, String messageId, Instant now) {
        jdbc.sql("""
                        UPDATE payouts.payouts SET status = 'returned', returned_at = :now, reason = :reason,
                            return_entry_id = :entryId, credited_to = :creditedTo, return_message_id = :messageId
                        WHERE id = :id AND status = 'paid'""")
                .param("id", payoutId)
                .param("now", PayoutsSql.timestamp(now))
                .param("reason", reason.code())
                .param("entryId", entryId)
                .param("creditedTo", creditedTo.code())
                .param("messageId", messageId)
                .update();
    }

    /** Newest first, paged by identifier. */
    public List<Payout> page(UUID organizationId, PayoutFilter filter, UUID after, int limit) {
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
        if (filter.batchId() != null) {
            sql.append(" AND batch_id = :batchId");
            params.put("batchId", filter.batchId());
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

    /** The organizations that have payouts waiting for a batch. */
    public List<UUID> organizationsWithRequested() {
        return jdbc.sql("SELECT DISTINCT organization_id FROM payouts.payouts WHERE status = 'requested'")
                .query(UUID.class)
                .list();
    }

    /** How many of the batch's payouts still wait for the bank's answer. */
    public long unansweredIn(UUID batchId) {
        return jdbc.sql(
                        "SELECT count(*) FROM payouts.payouts WHERE batch_id = :batchId AND status IN ('batched', 'sent')")
                .param("batchId", batchId)
                .query(Long.class)
                .single();
    }

    /** What sits in 2300 and in 2700 because of payouts, over every organization: count and amount of each. */
    public record Positions(long inTransitCount, long inTransitAmount, long toReturnCount, long toReturnAmount) {}

    public Positions positions() {
        return jdbc.sql("""
                        SELECT count(*) FILTER (WHERE status IN ('requested', 'batched', 'sent')) AS in_transit_count,
                               coalesce(sum(amount) FILTER (WHERE status IN ('requested', 'batched', 'sent')), 0) AS in_transit,
                               count(*) FILTER (WHERE credited_to = 'payouts_to_return') AS to_return_count,
                               coalesce(sum(amount) FILTER (WHERE credited_to = 'payouts_to_return'), 0) AS to_return
                        FROM payouts.payouts""")
                .query((rs, row) -> new Positions(
                        rs.getLong("in_transit_count"),
                        rs.getLong("in_transit"),
                        rs.getLong("to_return_count"),
                        rs.getLong("to_return")))
                .single();
    }

    /**
     * The wallet's payouts with a step in [from, to) ({@code to} null: no end): requested, cancelled, paid, rejected or
     * returned within it. For a merchant's settlement (ADR 105).
     */
    public List<Payout> withStepsIn(UUID organizationId, UUID walletId, java.time.Instant from, java.time.Instant to) {
        return jdbc.sql(SELECT + """
                        WHERE organization_id = :organizationId AND wallet_id = :walletId AND (
                            (requested_at >= :from AND (CAST(:to AS timestamptz) IS NULL OR requested_at < CAST(:to AS timestamptz)))
                            OR (cancelled_at >= :from AND (CAST(:to AS timestamptz) IS NULL OR cancelled_at < CAST(:to AS timestamptz)))
                            OR (paid_at >= :from AND (CAST(:to AS timestamptz) IS NULL OR paid_at < CAST(:to AS timestamptz)))
                            OR (rejected_at >= :from AND (CAST(:to AS timestamptz) IS NULL OR rejected_at < CAST(:to AS timestamptz)))
                            OR (returned_at >= :from AND (CAST(:to AS timestamptz) IS NULL OR returned_at < CAST(:to AS timestamptz))))
                        ORDER BY id""")
                .param("organizationId", organizationId)
                .param("walletId", walletId)
                .param("from", PayoutsSql.timestamp(from))
                .param("to", to == null ? null : PayoutsSql.timestamp(to), java.sql.Types.TIMESTAMP_WITH_TIMEZONE)
                .query(MAPPER)
                .list();
    }
}
