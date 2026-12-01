package com.iamcesarcuellar.ledger.accounts.internal;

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

@Repository
public class WalletRepository {

    private static final String SELECT = """
            SELECT w.id AS wallet_id, w.currency AS wallet_currency, w.created_at AS wallet_created_at,
                   h.id AS holder_id, h.kind AS holder_kind, h.name AS holder_name,
                   h.external_reference AS holder_external_reference, h.document_type AS holder_document_type,
                   h.document_number AS holder_document_number,
                   %s
            FROM accounts.wallets w
            JOIN accounts.holders h ON h.id = w.holder_id
            JOIN accounts.accounts a ON a.id = w.account_id
            """.formatted(AccountRepository.columns("a", "account_"));

    private static final RowMapper<WalletView> MAPPER = (rs, row) -> new WalletView(
            rs.getObject("wallet_id", UUID.class),
            rs.getString("wallet_currency"),
            HolderRepository.read(rs, "holder_"),
            AccountRepository.read(rs, "account_"),
            Sql.instant(rs, "wallet_created_at"));

    private final JdbcClient jdbc;

    public WalletRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<WalletView> find(UUID organizationId, UUID walletId) {
        return jdbc.sql(SELECT + "WHERE w.organization_id = :organizationId AND w.id = :id")
                .param("organizationId", organizationId)
                .param("id", walletId)
                .query(MAPPER)
                .optional();
    }

    public List<WalletView> findAll(UUID organizationId, Collection<UUID> walletIds) {
        return jdbc.sql(SELECT + "WHERE w.organization_id = :organizationId AND w.id IN (:ids)")
                .param("organizationId", organizationId)
                .param("ids", List.copyOf(walletIds))
                .query(MAPPER)
                .list();
    }

    public Optional<UUID> findIdByAccount(UUID organizationId, UUID accountId) {
        return jdbc.sql(
                        "SELECT id FROM accounts.wallets WHERE organization_id = :organizationId AND account_id = :accountId")
                .param("organizationId", organizationId)
                .param("accountId", accountId)
                .query(UUID.class)
                .optional();
    }

    public Optional<UUID> findIdByHolderAndCurrency(UUID holderId, String currency) {
        return jdbc.sql("SELECT id FROM accounts.wallets WHERE holder_id = :holderId AND currency = :currency")
                .param("holderId", holderId)
                .param("currency", currency)
                .query(UUID.class)
                .optional();
    }

    /**
     * One page of wallets, newest first, starting after the wallet {@code after} (when given).
     * Identifiers are time-ordered (UUID version 7): the next page holds the smaller ones, so no page
     * skips or repeats a row while wallets are being created.
     */
    public List<WalletView> page(UUID organizationId, WalletFilter filter, UUID after, int limit) {
        StringBuilder sql = new StringBuilder(SELECT).append("WHERE w.organization_id = :organizationId");
        Map<String, Object> params = new HashMap<>();
        params.put("organizationId", organizationId);
        if (filter.holderKind() != null) {
            sql.append(" AND h.kind = :holderKind");
            params.put("holderKind", filter.holderKind().code());
        }
        if (filter.currency() != null) {
            sql.append(" AND w.currency = :currency");
            params.put("currency", filter.currency());
        }
        if (filter.status() != null) {
            sql.append(" AND a.status = :status");
            params.put("status", filter.status().code());
        }
        if (filter.text() != null) {
            sql.append(" AND (h.name ILIKE :pattern OR h.external_reference ILIKE :pattern)");
            params.put("pattern", "%" + escapeLike(filter.text()) + "%");
        }
        if (after != null) {
            sql.append(" AND w.id < :after");
            params.put("after", after);
        }
        sql.append(" ORDER BY w.id DESC LIMIT :limit");
        params.put("limit", limit);
        return jdbc.sql(sql.toString()).params(params).query(MAPPER).list();
    }

    public void insert(
            UUID walletId, UUID organizationId, UUID holderId, String currency, UUID accountId, Instant now) {
        jdbc.sql("""
                        INSERT INTO accounts.wallets (id, organization_id, holder_id, currency, account_id, created_at)
                        VALUES (:id, :organizationId, :holderId, :currency, :accountId, :now)""")
                .param("id", walletId)
                .param("organizationId", organizationId)
                .param("holderId", holderId)
                .param("currency", currency)
                .param("accountId", accountId)
                .param("now", Sql.timestamp(now))
                .update();
    }

    /** Searched text is literal: the LIKE wildcards and the escape character lose their meaning. */
    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
