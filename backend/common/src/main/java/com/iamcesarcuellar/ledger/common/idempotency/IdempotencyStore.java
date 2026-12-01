package com.iamcesarcuellar.ledger.common.idempotency;

import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Keys and the responses stored under them, in {@code common.idempotency_keys}. A key is claimed by
 * inserting its row inside the transaction of the request's effect; a concurrent request with the
 * same key waits on the row's unique index until that transaction ends, and then finds the stored
 * response (commit) or claims the key itself (rollback).
 */
public class IdempotencyStore {

    /** A response kept under a key. Only successful responses are ever stored. */
    record StoredResponse(byte[] fingerprint, int status, String location, byte[] body) {}

    private final JdbcClient jdbc;

    public IdempotencyStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Claims the key for this request and returns nothing, or returns the response stored under it.
     * An expired key is claimed again, as if it had never been used.
     */
    Optional<StoredResponse> claimOrFind(
            IdempotencyScope scope, String key, String operation, byte[] fingerprint, Instant now, Instant expiresAt) {
        for (int attempt = 0; attempt < 2; attempt++) {
            boolean claimed = jdbc.sql("""
                            INSERT INTO common.idempotency_keys (scope_kind, scope_id, idempotency_key, operation, fingerprint,
                                created_at, expires_at)
                            VALUES (:kind, :scopeId, :key, :operation, :fingerprint, :now, :expiresAt)
                            ON CONFLICT (scope_kind, scope_id, idempotency_key) DO UPDATE
                                SET operation = EXCLUDED.operation, fingerprint = EXCLUDED.fingerprint,
                                    created_at = EXCLUDED.created_at, expires_at = EXCLUDED.expires_at,
                                    status_code = NULL, location = NULL, body = NULL
                                WHERE common.idempotency_keys.expires_at <= EXCLUDED.created_at
                            RETURNING true""")
                    .param("kind", scope.kind())
                    .param("scopeId", scope.id())
                    .param("key", key)
                    .param("operation", operation)
                    .param("fingerprint", fingerprint)
                    .param("now", timestamp(now))
                    .param("expiresAt", timestamp(expiresAt))
                    .query(Boolean.class)
                    .optional()
                    .isPresent();
            if (claimed) {
                return Optional.empty();
            }
            Optional<StoredResponse> stored = jdbc.sql("""
                            SELECT fingerprint, status_code, location, body FROM common.idempotency_keys
                            WHERE scope_kind = :kind AND scope_id = :scopeId AND idempotency_key = :key""")
                    .param("kind", scope.kind())
                    .param("scopeId", scope.id())
                    .param("key", key)
                    .query((rs, row) -> new StoredResponse(
                            rs.getBytes("fingerprint"),
                            rs.getInt("status_code"),
                            rs.getString("location"),
                            rs.getBytes("body")))
                    .optional();
            if (stored.isPresent()) {
                return stored;
            }
            // Purged between the two statements, at the very moment it expired: claim it again.
        }
        throw new IllegalStateException("The idempotency key could be neither claimed nor found");
    }

    /** The response stored under a key that is still honoured, without claiming it; nothing for an unused or expired key. */
    Optional<StoredResponse> findCompleted(IdempotencyScope scope, String key, Instant now) {
        return jdbc.sql("""
                        SELECT fingerprint, status_code, location, body FROM common.idempotency_keys
                        WHERE scope_kind = :kind AND scope_id = :scopeId AND idempotency_key = :key
                            AND expires_at > :now AND status_code IS NOT NULL""")
                .param("kind", scope.kind())
                .param("scopeId", scope.id())
                .param("key", key)
                .param("now", timestamp(now))
                .query((rs, row) -> new StoredResponse(
                        rs.getBytes("fingerprint"),
                        rs.getInt("status_code"),
                        rs.getString("location"),
                        rs.getBytes("body")))
                .optional();
    }

    /** Stores the response under the claimed key, in the transaction that claimed it. */
    void complete(IdempotencyScope scope, String key, int status, String location, byte[] body) {
        jdbc.sql("""
                        UPDATE common.idempotency_keys SET status_code = :status, location = :location, body = :body
                        WHERE scope_kind = :kind AND scope_id = :scopeId AND idempotency_key = :key""")
                .param("kind", scope.kind())
                .param("scopeId", scope.id())
                .param("key", key)
                .param("status", status)
                .param("location", location, Types.VARCHAR)
                .param("body", body, Types.BINARY)
                .update();
    }

    /** Deletes up to {@code limit} expired keys, skipping any that a request is claiming again right now. */
    int purgeExpired(Instant now, int limit) {
        return jdbc.sql("""
                        DELETE FROM common.idempotency_keys
                        WHERE (scope_kind, scope_id, idempotency_key) IN (
                            SELECT scope_kind, scope_id, idempotency_key FROM common.idempotency_keys
                            WHERE expires_at <= :now ORDER BY expires_at LIMIT :limit FOR UPDATE SKIP LOCKED)""").param("now", timestamp(now)).param("limit", limit).update();
    }

    private static OffsetDateTime timestamp(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
