package com.iamcesarcuellar.ledger.ledger.projection;

import com.iamcesarcuellar.ledger.ledger.events.MovementRecorded;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The movements projection, in explicit SQL: its rows are only what the events said, keyed by entry and line, so an
 * event applied twice writes nothing the second time and the projection is the same whatever order the events came in
 * (ADR 79). Reads of the ledger's own tables here only compare the projection with what it projects.
 */
@Repository
public class MovementRepository {

    /** One movement of an account, as the projection keeps it. */
    public record Movement(
            UUID entryId,
            int lineNumber,
            String side,
            long amount,
            String currency,
            String entryKind,
            String originType,
            UUID originId,
            UUID reverses,
            Instant recordedAt) {}

    /** Where the projection stands. */
    public record State(
            String status, int generation, Instant rebuildStartedAt, Instant rebuildFinishedAt, String rebuildTargets) {

        public boolean rebuilding() {
            return "rebuilding".equals(status);
        }
    }

    /** The debits, the credits and the number of the projected movements of an account. */
    public record Totals(long debits, long credits, long count) {}

    /** What the projection still lacks of the ledger: how many lines, and the instant of the oldest. */
    public record Missing(long lines, Instant oldest) {}

    /** The projection's fingerprint: how many movements it dumps, and the SHA-256 of the dump. */
    public record Fingerprint(long movements, String sha256) {}

    private final JdbcClient jdbc;

    public MovementRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Writes the movement unless it is there already; true when it was written. */
    boolean insert(UUID organizationId, UUID eventId, MovementRecorded movement) {
        return jdbc.sql("""
                        INSERT INTO ledger.movements (entry_id, line_no, organization_id, account_id, side, amount, currency,
                            entry_kind, origin_type, origin_id, reverses_entry_id, recorded_at, event_id)
                        VALUES (:entryId, :lineNo, :organizationId, :accountId, :side, :amount, :currency, :kind, :originType,
                            :originId, :reverses, :recordedAt, :eventId)
                        ON CONFLICT (entry_id, line_no) DO NOTHING""")
                        .param("entryId", movement.entryId())
                        .param("lineNo", movement.lineNumber())
                        .param("organizationId", organizationId)
                        .param("accountId", movement.accountId())
                        .param("side", movement.side())
                        .param("amount", movement.amount())
                        .param("currency", movement.currency())
                        .param("kind", movement.entryKind())
                        .param(
                                "originType",
                                movement.origin() == null
                                        ? null
                                        : movement.origin().type(),
                                Types.VARCHAR)
                        .param(
                                "originId",
                                movement.origin() == null
                                        ? null
                                        : movement.origin().id(),
                                Types.OTHER)
                        .param("reverses", movement.reverses(), Types.OTHER)
                        .param("recordedAt", timestamp(movement.recordedAt()))
                        .param("eventId", eventId)
                        .update()
                == 1;
    }

    /**
     * One page of the account's movements, newest first, after the movement (afterEntry, afterLine) when given, within
     * [fromId, toId) when given: entry identifiers carry their instant.
     */
    List<Movement> page(
            UUID organizationId,
            UUID accountId,
            UUID fromId,
            UUID toId,
            UUID afterEntry,
            Integer afterLine,
            int limit) {
        StringBuilder sql = new StringBuilder("""
                SELECT entry_id, line_no, side, amount, currency, entry_kind, origin_type, origin_id, reverses_entry_id,
                       recorded_at
                FROM ledger.movements
                WHERE organization_id = :organizationId AND account_id = :accountId""");
        Map<String, Object> params = new HashMap<>();
        params.put("organizationId", organizationId);
        params.put("accountId", accountId);
        if (fromId != null) {
            sql.append(" AND entry_id >= :fromId");
            params.put("fromId", fromId);
        }
        if (toId != null) {
            sql.append(" AND entry_id < :toId");
            params.put("toId", toId);
        }
        if (afterEntry != null) {
            sql.append(" AND (entry_id, line_no) < (:afterEntry, :afterLine)");
            params.put("afterEntry", afterEntry);
            params.put("afterLine", afterLine);
        }
        sql.append(" ORDER BY entry_id DESC, line_no DESC LIMIT :limit");
        params.put("limit", limit);
        return jdbc.sql(sql.toString())
                .params(params)
                .query((rs, row) -> movement(rs))
                .list();
    }

    /**
     * The account's balance on its normal side after the movement (entryId, lineNumber), counting every movement up to
     * it in the order of entries and lines.
     */
    long balanceThrough(UUID accountId, String normalSide, UUID entryId, int lineNumber) {
        return jdbc.sql("""
                        SELECT coalesce(sum(CASE WHEN side = :normalSide THEN amount ELSE -amount END), 0)
                        FROM ledger.movements
                        WHERE account_id = :accountId AND (entry_id, line_no) <= (:entryId, :lineNo)""")
                .param("normalSide", normalSide)
                .param("accountId", accountId)
                .param("entryId", entryId)
                .param("lineNo", lineNumber)
                .query(Long.class)
                .single();
    }

    /** The account's balance on its normal side counting the movements of entries before {@code beforeId}. */
    long balanceBefore(UUID accountId, String normalSide, UUID beforeId) {
        return jdbc.sql("""
                        SELECT coalesce(sum(CASE WHEN side = :normalSide THEN amount ELSE -amount END), 0)
                        FROM ledger.movements WHERE account_id = :accountId AND entry_id < :beforeId""")
                .param("normalSide", normalSide)
                .param("accountId", accountId)
                .param("beforeId", beforeId)
                .query(Long.class)
                .single();
    }

    /** The debits, the credits and the number of the account's movements within [fromId, toId), each bound optional. */
    Totals totals(UUID accountId, UUID fromId, UUID toId) {
        StringBuilder sql = new StringBuilder("""
                SELECT coalesce(sum(amount) FILTER (WHERE side = 'debit'), 0) AS debits,
                       coalesce(sum(amount) FILTER (WHERE side = 'credit'), 0) AS credits,
                       count(*) AS movements
                FROM ledger.movements WHERE account_id = :accountId""");
        Map<String, Object> params = new HashMap<>();
        params.put("accountId", accountId);
        if (fromId != null) {
            sql.append(" AND entry_id >= :fromId");
            params.put("fromId", fromId);
        }
        if (toId != null) {
            sql.append(" AND entry_id < :toId");
            params.put("toId", toId);
        }
        return jdbc.sql(sql.toString())
                .params(params)
                .query((rs, row) -> new Totals(rs.getLong("debits"), rs.getLong("credits"), rs.getLong("movements")))
                .single();
    }

    /** The instant of the account's oldest ledger line that the projection does not show yet, if any. */
    Optional<Instant> oldestMissing(UUID accountId) {
        return jdbc.sql("""
                        SELECT uuid_extract_timestamp(l.entry_id) AS oldest
                        FROM ledger.entry_lines l
                        WHERE l.account_id = :accountId
                            AND NOT EXISTS (SELECT 1 FROM ledger.movements m WHERE m.entry_id = l.entry_id AND m.line_no = l.line_no)
                        ORDER BY l.entry_id, l.line_no
                        LIMIT 1""")
                .param("accountId", accountId)
                .query((rs, row) -> instant(rs, "oldest"))
                .optional();
    }

    /** Over the whole ledger: how many lines the projection does not show yet, and the instant of the oldest. */
    Missing missing() {
        return jdbc.sql("""
                        SELECT count(*) AS lines, min(uuid_extract_timestamp(l.entry_id)) AS oldest
                        FROM ledger.entry_lines l
                        WHERE NOT EXISTS (SELECT 1 FROM ledger.movements m WHERE m.entry_id = l.entry_id AND m.line_no = l.line_no)""")
                .query((rs, row) -> new Missing(rs.getLong("lines"), instant(rs, "oldest")))
                .single();
    }

    /**
     * The fingerprint of the projection (ADR 79): its movements of entries recorded before {@code beforeId} (all of them
     * when null), one line of text each in a fixed order and with fixed formats, and the SHA-256 of those lines joined by
     * line feeds. Two projections with the same fingerprint hold byte for byte the same movements.
     */
    Fingerprint fingerprint(UUID beforeId) {
        return jdbc.sql("""
                        SELECT count(*) AS movements,
                               encode(sha256(convert_to(coalesce(string_agg(concat_ws('|', entry_id, line_no, organization_id,
                                   account_id, side, amount, currency, entry_kind, coalesce(origin_type, ''),
                                   coalesce(origin_id::text, ''), coalesce(reverses_entry_id::text, ''),
                                   to_char(recorded_at AT TIME ZONE 'UTC', 'YYYY-MM-DD"T"HH24:MI:SS.MS"Z"'), event_id),
                                   E'\\n' ORDER BY entry_id, line_no), ''), 'UTF8')), 'hex') AS sha256
                        FROM ledger.movements
                        WHERE CAST(:beforeId AS uuid) IS NULL OR entry_id < CAST(:beforeId AS uuid)""")
                .param("beforeId", beforeId, Types.OTHER)
                .query((rs, row) -> new Fingerprint(rs.getLong("movements"), rs.getString("sha256")))
                .single();
    }

    State state() {
        return jdbc.sql("""
                        SELECT status, generation, rebuild_started_at, rebuild_finished_at, rebuild_targets
                        FROM ledger.movements_projection WHERE name = 'movements'""")
                .query((rs, row) -> new State(
                        rs.getString("status"),
                        rs.getInt("generation"),
                        instant(rs, "rebuild_started_at"),
                        instant(rs, "rebuild_finished_at"),
                        rs.getString("rebuild_targets")))
                .single();
    }

    /** Locks the projection's state row: rebuilds and their end are taken one at a time. */
    State lockState() {
        return jdbc.sql("""
                        SELECT status, generation, rebuild_started_at, rebuild_finished_at, rebuild_targets
                        FROM ledger.movements_projection WHERE name = 'movements' FOR UPDATE""")
                .query((rs, row) -> new State(
                        rs.getString("status"),
                        rs.getInt("generation"),
                        instant(rs, "rebuild_started_at"),
                        instant(rs, "rebuild_finished_at"),
                        rs.getString("rebuild_targets")))
                .single();
    }

    /** Deletes every movement and marks the projection rebuilding, towards these end offsets of the topic. */
    int startRebuild(String targets, Instant now) {
        int deleted = jdbc.sql("DELETE FROM ledger.movements").update();
        jdbc.sql("""
                        UPDATE ledger.movements_projection
                        SET status = 'rebuilding', generation = generation + 1, rebuild_started_at = :now,
                            rebuild_finished_at = NULL, rebuild_targets = :targets
                        WHERE name = 'movements'""").param("now", timestamp(now)).param("targets", targets).update();
        return deleted;
    }

    void finishRebuild(Instant now) {
        jdbc.sql("""
                        UPDATE ledger.movements_projection SET status = 'ready', rebuild_finished_at = :now, rebuild_targets = NULL
                        WHERE name = 'movements' AND status = 'rebuilding'""").param("now", timestamp(now)).update();
    }

    private static Movement movement(ResultSet rs) throws SQLException {
        return new Movement(
                rs.getObject("entry_id", UUID.class),
                rs.getInt("line_no"),
                rs.getString("side"),
                rs.getLong("amount"),
                rs.getString("currency"),
                rs.getString("entry_kind"),
                rs.getString("origin_type"),
                rs.getObject("origin_id", UUID.class),
                rs.getObject("reverses_entry_id", UUID.class),
                instant(rs, "recorded_at"));
    }

    private static OffsetDateTime timestamp(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
