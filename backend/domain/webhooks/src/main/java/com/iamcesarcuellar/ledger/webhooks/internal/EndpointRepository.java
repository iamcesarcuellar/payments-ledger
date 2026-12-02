package com.iamcesarcuellar.ledger.webhooks.internal;

import com.iamcesarcuellar.ledger.webhooks.EndpointStatus;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Webhook destinations, in explicit SQL, each scoped to its organization. A destination's row is locked with
 * {@code FOR NO KEY UPDATE} before any of its deliveries' (ADR 84): that lock never blocks the consumer, whose new
 * deliveries only key-share it.
 */
@Repository
public class EndpointRepository {

    private static final String SELECT = """
            SELECT id, organization_id, url, description, event_types, status, disabled_reason, status_changed_at,
                   status_changed_by, secret, secret_rotated_at, consecutive_failures, created_at, created_by
            FROM webhooks.endpoints
            """;

    /** The place of a destination's sealed secret, which its sealing names (ADR 173). */
    public static String place(UUID endpointId) {
        return "webhooks.endpoints.secret:" + endpointId;
    }

    private final JdbcClient jdbc;

    public EndpointRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    void insert(Endpoint endpoint) {
        jdbc.sql("""
                        INSERT INTO webhooks.endpoints (id, organization_id, url, description, event_types, status,
                            status_changed_at, status_changed_by, secret, secret_rotated_at, created_at, created_by)
                        VALUES (:id, :organizationId, :url, :description, CAST(:eventTypes AS text[]), 'active', :createdAt,
                            :createdBy, :secret, :createdAt, :createdAt, :createdBy)""")
                .param("id", endpoint.id())
                .param("organizationId", endpoint.organizationId())
                .param("url", endpoint.url())
                .param("description", endpoint.description())
                .param("eventTypes", textArray(endpoint.eventTypes()))
                .param("secret", endpoint.secret())
                .param("createdAt", timestamp(endpoint.createdAt()))
                .param("createdBy", endpoint.createdBy())
                .update();
    }

    Optional<Endpoint> find(UUID organizationId, UUID endpointId) {
        return jdbc.sql(SELECT + "WHERE organization_id = :organizationId AND id = :id")
                .param("organizationId", organizationId)
                .param("id", endpointId)
                .query((rs, row) -> read(rs))
                .optional();
    }

    /** Locks the destination until the transaction ends: the first lock of every change of it or of its deliveries. */
    Optional<Endpoint> lock(UUID organizationId, UUID endpointId) {
        return jdbc.sql(SELECT + "WHERE organization_id = :organizationId AND id = :id FOR NO KEY UPDATE")
                .param("organizationId", organizationId)
                .param("id", endpointId)
                .query((rs, row) -> read(rs))
                .optional();
    }

    /** The organization's destinations, newest first. */
    List<Endpoint> list(UUID organizationId) {
        return jdbc.sql(SELECT + "WHERE organization_id = :organizationId ORDER BY id DESC")
                .param("organizationId", organizationId)
                .query((rs, row) -> read(rs))
                .list();
    }

    /** The organization's active destinations that take events of this type. */
    List<UUID> activeFor(UUID organizationId, String eventType) {
        return jdbc.sql("""
                        SELECT id FROM webhooks.endpoints
                        WHERE organization_id = :organizationId AND status = 'active' AND :eventType = ANY (event_types)
                        ORDER BY id""")
                .param("organizationId", organizationId)
                .param("eventType", eventType)
                .query(UUID.class)
                .list();
    }

    /** Sets the status of a locked destination; resuming starts its count of failed deliveries again. */
    void status(UUID endpointId, EndpointStatus status, String disabledReason, Instant at, UUID by) {
        jdbc.sql("""
                        UPDATE webhooks.endpoints
                        SET status = :status, disabled_reason = :reason, status_changed_at = :at, status_changed_by = :by,
                            consecutive_failures = CASE WHEN :status = 'active' THEN 0 ELSE consecutive_failures END
                        WHERE id = :id""")
                .param("id", endpointId)
                .param("status", status.code())
                .param("reason", disabledReason, Types.VARCHAR)
                .param("at", timestamp(at))
                .param("by", by)
                .update();
    }

    void rotate(UUID endpointId, String secret, Instant at) {
        jdbc.sql("UPDATE webhooks.endpoints SET secret = :secret, secret_rotated_at = :at WHERE id = :id")
                .param("id", endpointId)
                .param("secret", secret)
                .param("at", timestamp(at))
                .update();
    }

    /** One more failed delivery in a row of a locked destination; returns how many there are now. */
    int failedOnce(UUID endpointId) {
        return jdbc.sql("""
                        UPDATE webhooks.endpoints SET consecutive_failures = consecutive_failures + 1 WHERE id = :id
                        RETURNING consecutive_failures""").param("id", endpointId).query(Integer.class).single();
    }

    /** A delivery of a locked destination was delivered: its failures in a row start again from zero. */
    void delivered(UUID endpointId) {
        jdbc.sql("UPDATE webhooks.endpoints SET consecutive_failures = 0 WHERE id = :id AND consecutive_failures <> 0")
                .param("id", endpointId)
                .update();
    }

    private static Endpoint read(ResultSet rs) throws SQLException {
        Array types = rs.getArray("event_types");
        List<String> eventTypes = types == null ? List.of() : Arrays.asList((String[]) types.getArray());
        return new Endpoint(
                rs.getObject("id", UUID.class),
                rs.getObject("organization_id", UUID.class),
                rs.getString("url"),
                rs.getString("description"),
                List.copyOf(eventTypes),
                EndpointStatus.fromCode(rs.getString("status")),
                rs.getString("disabled_reason"),
                instant(rs, "status_changed_at"),
                rs.getObject("status_changed_by", UUID.class),
                rs.getString("secret"),
                instant(rs, "secret_rotated_at"),
                rs.getInt("consecutive_failures"),
                instant(rs, "created_at"),
                rs.getObject("created_by", UUID.class));
    }

    /** A text[] literal of PostgreSQL, quoting every element: types are lowercase words, dots and underscores. */
    private static String textArray(List<String> values) {
        StringBuilder literal = new StringBuilder("{");
        for (int index = 0; index < values.size(); index++) {
            if (index > 0) {
                literal.append(',');
            }
            literal.append('"')
                    .append(values.get(index).replace("\\", "\\\\").replace("\"", "\\\""))
                    .append('"');
        }
        return literal.append('}').toString();
    }

    static OffsetDateTime timestamp(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
