package com.iamcesarcuellar.ledger.payments.internal;

import com.iamcesarcuellar.ledger.payments.KeyStatus;
import com.iamcesarcuellar.ledger.payments.KeyType;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Payment keys of wallets, in explicit SQL. A key row is locked alone: no other lock is ever held with it (ADR 44). */
@Repository
public class KeyRepository {

    private static final String SELECT = """
            SELECT id, organization_id, wallet_id, key_type, key_value, status, request_key, created_at, created_by,
                   activated_at, cancel_requested_at, cancelled_by, cancelled_at, refused_at, refusal
            FROM payments.wallet_keys
            """;

    private static final RowMapper<WalletKey> MAPPER = (rs, row) -> new WalletKey(
            rs.getObject("id", UUID.class),
            rs.getObject("organization_id", UUID.class),
            rs.getObject("wallet_id", UUID.class),
            KeyType.fromCode(rs.getString("key_type")),
            rs.getString("key_value"),
            KeyStatus.fromCode(rs.getString("status")),
            rs.getString("request_key"),
            PaymentsSql.instant(rs, "created_at"),
            rs.getObject("created_by", UUID.class),
            PaymentsSql.instant(rs, "activated_at"),
            PaymentsSql.instant(rs, "cancel_requested_at"),
            rs.getObject("cancelled_by", UUID.class),
            PaymentsSql.instant(rs, "cancelled_at"),
            PaymentsSql.instant(rs, "refused_at"),
            rs.getString("refusal"));

    private final JdbcClient jdbc;

    public KeyRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<WalletKey> ofWallet(UUID organizationId, UUID walletId) {
        return jdbc.sql(SELECT + "WHERE organization_id = :organizationId AND wallet_id = :walletId ORDER BY id DESC")
                .param("organizationId", organizationId)
                .param("walletId", walletId)
                .query(MAPPER)
                .list();
    }

    public Optional<WalletKey> find(UUID organizationId, UUID keyId) {
        return jdbc.sql(SELECT + "WHERE organization_id = :organizationId AND id = :id")
                .param("organizationId", organizationId)
                .param("id", keyId)
                .query(MAPPER)
                .optional();
    }

    public Optional<WalletKey> lock(UUID keyId) {
        return jdbc.sql(SELECT + "WHERE id = :id FOR UPDATE")
                .param("id", keyId)
                .query(MAPPER)
                .optional();
    }

    /** The organization's live key (pending, active or cancelling) with that type and value, if any. */
    public Optional<WalletKey> findLive(UUID organizationId, KeyType type, String value) {
        return jdbc.sql(SELECT + """
                        WHERE organization_id = :organizationId AND key_type = :type AND key_value = :value
                            AND status IN ('pending', 'active', 'cancelling')""")
                .param("organizationId", organizationId)
                .param("type", type.code())
                .param("value", value)
                .query(MAPPER)
                .optional();
    }

    /** The live key that a retry of this request finds: the one it registered itself, on this wallet. */
    public Optional<WalletKey> findByRequest(UUID organizationId, UUID walletId, KeyType type, String requestKey) {
        return jdbc.sql(SELECT + """
                        WHERE organization_id = :organizationId AND wallet_id = :walletId AND key_type = :type
                            AND request_key = :requestKey AND status IN ('pending', 'active')""")
                .param("organizationId", organizationId)
                .param("walletId", walletId)
                .param("type", type.code())
                .param("requestKey", requestKey)
                .query(MAPPER)
                .optional();
    }

    /** Inserts a pending key; false when another live key of the organization already has the type and value. */
    public boolean insertPending(WalletKey key) {
        return jdbc.sql("""
                        INSERT INTO payments.wallet_keys (id, organization_id, wallet_id, key_type, key_value, status, request_key,
                            created_at, created_by)
                        VALUES (:id, :organizationId, :walletId, :type, :value, 'pending', :requestKey, :createdAt, :createdBy)
                        ON CONFLICT (organization_id, key_type, key_value) WHERE status IN ('pending', 'active', 'cancelling')
                        DO NOTHING""")
                        .param("id", key.id())
                        .param("organizationId", key.organizationId())
                        .param("walletId", key.walletId())
                        .param("type", key.type().code())
                        .param("value", key.value())
                        .param("requestKey", key.requestKey(), Types.VARCHAR)
                        .param("createdAt", PaymentsSql.timestamp(key.createdAt()))
                        .param("createdBy", key.createdBy())
                        .update()
                == 1;
    }

    public void activate(UUID keyId, Instant now) {
        jdbc.sql(
                        "UPDATE payments.wallet_keys SET status = 'active', activated_at = :now WHERE id = :id AND status = 'pending'")
                .param("id", keyId)
                .param("now", PaymentsSql.timestamp(now))
                .update();
    }

    public void refuse(UUID keyId, String refusal, Instant now) {
        jdbc.sql("""
                        UPDATE payments.wallet_keys SET status = 'refused', refused_at = :now, refusal = :refusal
                        WHERE id = :id AND status = 'pending'""")
                .param("id", keyId)
                .param("refusal", refusal)
                .param("now", PaymentsSql.timestamp(now))
                .update();
    }

    public void startCancelling(UUID keyId, UUID cancelledBy, Instant now) {
        jdbc.sql("""
                        UPDATE payments.wallet_keys SET status = 'cancelling', cancel_requested_at = :now, cancelled_by = :by
                        WHERE id = :id AND status = 'active'""")
                .param("id", keyId)
                .param("by", cancelledBy)
                .param("now", PaymentsSql.timestamp(now))
                .update();
    }

    public void cancelled(UUID keyId, Instant now) {
        jdbc.sql(
                        "UPDATE payments.wallet_keys SET status = 'cancelled', cancelled_at = :now WHERE id = :id AND status = 'cancelling'")
                .param("id", keyId)
                .param("now", PaymentsSql.timestamp(now))
                .update();
    }

    /** The active key with that type and value, for a payment: only an active key receives money. */
    public Optional<WalletKey> findActive(UUID organizationId, String type, String value) {
        return jdbc.sql(SELECT + """
                        WHERE organization_id = :organizationId AND key_type = :type AND key_value = :value AND status = 'active'""")
                .param("organizationId", organizationId)
                .param("type", type)
                .param("value", value)
                .query(MAPPER)
                .optional();
    }

    /** Registrations and cancellations started before {@code before} and still unsettled, oldest first. */
    public List<WalletKey> unsettled(Instant before, int limit) {
        return jdbc.sql(SELECT + """
                        WHERE status IN ('pending', 'cancelling') AND coalesce(cancel_requested_at, created_at) < :before
                        ORDER BY created_at LIMIT :limit""")
                .param("before", PaymentsSql.timestamp(before))
                .param("limit", limit)
                .query(MAPPER)
                .list();
    }
}
