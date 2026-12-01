package com.iamcesarcuellar.ledger.ledger.internal;

import com.iamcesarcuellar.ledger.ledger.Hold;
import com.iamcesarcuellar.ledger.ledger.HoldStatus;
import com.iamcesarcuellar.ledger.ledger.Origin;
import java.sql.ResultSet;
import java.sql.SQLException;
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
 * Holds, in explicit SQL. A hold is inserted active and updated once, when it is resolved; the database
 * refuses every other change and every delete (ADR 28). Every query is scoped to one organization.
 */
@Repository
public class HoldRepository {

    private static final String COLUMNS = """
            id, organization_id, account_id, currency, amount, status, description, created_at, created_by,
            expires_at, origin_type, origin_id, resolved_at, resolved_by, captured_amount, capture_entry_id""";
    private static final String SELECT = "SELECT " + COLUMNS + " FROM ledger.holds ";
    private static final RowMapper<Hold> MAPPER = (rs, row) -> read(rs);

    private final JdbcClient jdbc;

    public HoldRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    void insert(Hold hold) {
        jdbc.sql("""
                        INSERT INTO ledger.holds (id, organization_id, account_id, currency, amount, status, description,
                            created_at, created_by, expires_at, origin_type, origin_id)
                        VALUES (:id, :organizationId, :accountId, :currency, :amount, 'active', :description, :createdAt,
                            :createdBy, :expiresAt, :originType, :originId)""")
                .param("id", hold.id())
                .param("organizationId", hold.organizationId())
                .param("accountId", hold.accountId())
                .param("currency", hold.currency())
                .param("amount", hold.amount())
                .param("description", hold.description())
                .param("createdAt", LedgerSql.timestamp(hold.createdAt()))
                .param("createdBy", hold.createdBy())
                .param("expiresAt", LedgerSql.timestamp(hold.expiresAt()))
                .param(
                        "originType",
                        hold.origin() == null ? null : hold.origin().type(),
                        Types.VARCHAR)
                .param("originId", hold.origin() == null ? null : hold.origin().id(), Types.OTHER)
                .update();
    }

    Optional<Hold> find(UUID organizationId, UUID holdId) {
        return byId(organizationId, holdId, "");
    }

    /** Locks the hold until the transaction ends: the first lock of a capture or a release (ADR 44). */
    Optional<Hold> lockForUpdate(UUID organizationId, UUID holdId) {
        return byId(organizationId, holdId, " FOR UPDATE");
    }

    private Optional<Hold> byId(UUID organizationId, UUID holdId, String lock) {
        return jdbc.sql(SELECT + "WHERE organization_id = :organizationId AND id = :id" + lock)
                .param("organizationId", organizationId)
                .param("id", holdId)
                .query(MAPPER)
                .optional();
    }

    /** Resolves a locked, active hold as captured by the entry, and returns it as stored. */
    Hold markCaptured(UUID holdId, long capturedAmount, UUID entryId, Instant at, UUID capturedBy) {
        return jdbc.sql("""
                        UPDATE ledger.holds
                        SET status = 'captured', captured_amount = :captured, capture_entry_id = :entryId,
                            resolved_at = :at, resolved_by = :by
                        WHERE id = :id AND status = 'active'""" + " RETURNING " + COLUMNS)
                .param("id", holdId)
                .param("captured", capturedAmount)
                .param("entryId", entryId)
                .param("at", LedgerSql.timestamp(at))
                .param("by", capturedBy)
                .query(MAPPER)
                .optional()
                .orElseThrow(() -> new IllegalStateException("Hold " + holdId + " was not active under its lock"));
    }

    /** Resolves a locked, active hold as released, and returns it as stored. */
    Hold markReleased(UUID holdId, Instant at, UUID releasedBy) {
        return jdbc.sql("""
                        UPDATE ledger.holds SET status = 'released', resolved_at = :at, resolved_by = :by
                        WHERE id = :id AND status = 'active'""" + " RETURNING " + COLUMNS)
                .param("id", holdId)
                .param("at", LedgerSql.timestamp(at))
                .param("by", releasedBy)
                .query(MAPPER)
                .optional()
                .orElseThrow(() -> new IllegalStateException("Hold " + holdId + " was not active under its lock"));
    }

    /**
     * One page of holds, newest first, starting after the hold {@code after} (when given). Identifiers are
     * time-ordered (UUID version 7), so no page skips or repeats a hold while others are placed.
     */
    List<Hold> page(UUID organizationId, HoldFilter filter, UUID after, int limit) {
        StringBuilder sql = new StringBuilder(SELECT).append("WHERE organization_id = :organizationId");
        Map<String, Object> params = new HashMap<>();
        params.put("organizationId", organizationId);
        if (filter.accountId() != null) {
            sql.append(" AND account_id = :accountId");
            params.put("accountId", filter.accountId());
        }
        if (filter.status() != null) {
            sql.append(" AND status = :status");
            params.put("status", filter.status().code());
        }
        if (after != null) {
            sql.append(" AND id < :after");
            params.put("after", after);
        }
        sql.append(" ORDER BY id DESC LIMIT :limit");
        params.put("limit", limit);
        return jdbc.sql(sql.toString()).params(params).query(MAPPER).list();
    }

    /** A hold as stored; the captured amount, empty in the database until a capture, reads as zero. */
    private static Hold read(ResultSet rs) throws SQLException {
        String originType = rs.getString("origin_type");
        return new Hold(
                rs.getObject("id", UUID.class),
                rs.getObject("organization_id", UUID.class),
                rs.getObject("account_id", UUID.class),
                rs.getString("currency"),
                rs.getLong("amount"),
                HoldStatus.fromCode(rs.getString("status")),
                rs.getString("description"),
                LedgerSql.instant(rs, "created_at"),
                rs.getObject("created_by", UUID.class),
                LedgerSql.instant(rs, "expires_at"),
                originType == null ? null : new Origin(originType, rs.getObject("origin_id", UUID.class)),
                LedgerSql.instant(rs, "resolved_at"),
                rs.getObject("resolved_by", UUID.class),
                rs.getLong("captured_amount"),
                rs.getObject("capture_entry_id", UUID.class));
    }
}
