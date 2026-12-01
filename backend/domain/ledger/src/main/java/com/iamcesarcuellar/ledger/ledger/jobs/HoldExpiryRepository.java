package com.iamcesarcuellar.ledger.ledger.jobs;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The SQL of the expiry job, which owns nothing but this: it takes active holds whose expiry has come, in
 * batches, returns what they hold to their balances and marks them expired, all in one transaction.
 */
class HoldExpiryRepository {

    /**
     * An active hold whose expiry has come, locked by this job, with what its event tells: its organization, account,
     * amount and currency, when it was placed and was due, and the operation it comes from (or none).
     */
    record DueHold(
            UUID id,
            UUID organizationId,
            UUID accountId,
            long amount,
            String currency,
            Instant createdAt,
            Instant expiresAt,
            String originType,
            UUID originId) {}

    /** How many holds wait past their expiry (counted up to a cap), and the expiry of the oldest. */
    record Waiting(long count, Instant oldest) {}

    static final int COUNT_CAP = 1_000_000;

    private final JdbcClient jdbc;

    HoldExpiryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Locks up to {@code limit} active holds whose expiry has come by {@code now}, oldest expiry first,
     * skipping those another transaction holds: a capture or a release of that very hold, which resolves it
     * anyway, or another worker.
     */
    List<DueHold> takeDue(Instant now, int limit) {
        return jdbc.sql("""
                        SELECT id, organization_id, account_id, amount, currency, created_at, expires_at, origin_type, origin_id
                        FROM ledger.holds
                        WHERE status = 'active' AND expires_at <= :now
                        ORDER BY expires_at, id
                        LIMIT :limit
                        FOR UPDATE SKIP LOCKED""")
                .param("now", timestamp(now))
                .param("limit", limit)
                .query((rs, row) -> new DueHold(
                        rs.getObject("id", UUID.class),
                        rs.getObject("organization_id", UUID.class),
                        rs.getObject("account_id", UUID.class),
                        rs.getLong("amount"),
                        rs.getString("currency"),
                        rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                        rs.getObject("expires_at", OffsetDateTime.class).toInstant(),
                        rs.getString("origin_type"),
                        rs.getObject("origin_id", UUID.class)))
                .list();
    }

    /** Locks the balances of the accounts whose holds expire, in account order, before any of them moves (ADR 44). */
    void lockBalances(Collection<UUID> accountIds) {
        jdbc.sql("""
                        SELECT account_id FROM ledger.balances WHERE account_id IN (:ids)
                        ORDER BY account_id FOR NO KEY UPDATE""").param("ids", List.copyOf(accountIds)).query(UUID.class).list();
    }

    /** Returns what expiring holds set aside on an account, which is locked. */
    void release(UUID accountId, long amount, Instant now) {
        jdbc.sql("UPDATE ledger.balances SET held = held - :amount, updated_at = :now WHERE account_id = :accountId")
                .param("accountId", accountId)
                .param("amount", amount)
                .param("now", timestamp(now))
                .update();
    }

    void markExpired(List<UUID> holdIds, Instant now) {
        jdbc.sql(
                        "UPDATE ledger.holds SET status = 'expired', resolved_at = :now WHERE id IN (:ids) AND status = 'active'")
                .param("ids", holdIds)
                .param("now", timestamp(now))
                .update();
    }

    Waiting waiting(Instant now) {
        return jdbc.sql("""
                        SELECT (SELECT count(*) FROM (
                                    SELECT 1 FROM ledger.holds WHERE status = 'active' AND expires_at <= :now LIMIT :cap) capped)
                                   AS waiting,
                               (SELECT expires_at FROM ledger.holds WHERE status = 'active' AND expires_at <= :now
                                    ORDER BY expires_at LIMIT 1) AS oldest""")
                .param("now", timestamp(now))
                .param("cap", COUNT_CAP)
                .query((rs, row) -> {
                    OffsetDateTime oldest = rs.getObject("oldest", OffsetDateTime.class);
                    return new Waiting(rs.getLong("waiting"), oldest == null ? null : oldest.toInstant());
                })
                .single();
    }

    private static OffsetDateTime timestamp(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
