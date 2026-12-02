package com.iamcesarcuellar.ledger.common.events;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The outbox as the relay, the purge and the status read it, in explicit SQL. Only this class and {@link Outbox} touch
 * the outbox's tables. The relay claims a lane with {@code FOR UPDATE SKIP LOCKED} and holds it while it publishes, so
 * that no two relays publish the same lane at once; the events of a lane go out oldest position first (ADR 74).
 */
public class OutboxStore {

    /** An event waiting in the outbox, as the relay publishes it. */
    public record Pending(
            long position,
            UUID eventId,
            String topic,
            String eventType,
            int schemaVersion,
            UUID organizationId,
            UUID key,
            Instant occurredAt,
            String traceparent,
            String message) {}

    /** How many events wait to be published, and when the oldest of them was written. */
    public record Status(long pending, Instant oldestPendingAt) {}

    private final JdbcClient jdbc;

    public OutboxStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Stops a lane, in the caller's transaction, because Kafka refused one of its events for good (ADR 137): no relay
     * claims it again until the stop is cleared. It answers whether this call stopped it.
     */
    public boolean stopLane(int lane, UUID eventId, String reason, Instant now) {
        String said = reason == null || reason.isBlank() ? "refused" : reason.strip();
        return jdbc.sql("""
                        UPDATE common.outbox_lanes SET stopped_at = :now, stopped_by_event = :event, stopped_reason = :reason
                        WHERE lane = :lane AND stopped_at IS NULL""")
                        .param("now", timestamp(now))
                        .param("event", eventId)
                        .param("reason", said.length() > 500 ? said.substring(0, 500) : said)
                        .param("lane", lane)
                        .update()
                == 1;
    }

    /** How many lanes are stopped. */
    public long stoppedLanes() {
        return jdbc.sql("SELECT count(*) FROM common.outbox_lanes WHERE stopped_at IS NOT NULL")
                .query(Long.class)
                .single();
    }

    /**
     * Claims, in the caller's transaction and until it ends, a lane that has events to publish, that no other relay
     * holds and that is not stopped: the one claimed longest ago first, so that every lane gets its turn.
     */
    public Optional<Integer> claimLane(Instant now) {
        return jdbc.sql("""
                        UPDATE common.outbox_lanes SET last_claimed_at = :now
                        WHERE lane = (
                            SELECT l.lane FROM common.outbox_lanes l
                            WHERE l.stopped_at IS NULL
                              AND EXISTS (SELECT 1 FROM common.outbox o WHERE o.lane = l.lane AND o.published_at IS NULL)
                            ORDER BY l.last_claimed_at NULLS FIRST, l.lane
                            LIMIT 1
                            FOR UPDATE SKIP LOCKED)
                        RETURNING lane""").param("now", timestamp(now)).query(Integer.class).optional();
    }

    /** The lane's oldest unpublished events, in the order they were written, locked until the caller's transaction ends. */
    public List<Pending> pending(int lane, int limit) {
        return jdbc.sql("""
                        SELECT position, event_id, topic, event_type, schema_version, organization_id, event_key, occurred_at,
                               traceparent, message
                        FROM common.outbox
                        WHERE lane = :lane AND published_at IS NULL
                        ORDER BY position
                        LIMIT :limit
                        FOR UPDATE""")
                .param("lane", lane)
                .param("limit", limit)
                .query((rs, row) -> pending(rs))
                .list();
    }

    /** The last position a relay sent of the lane, whether Kafka confirmed it or not; zero when none was ever sent. */
    public long lastSent(int lane) {
        return jdbc.sql("SELECT last_position FROM common.outbox_sent WHERE lane = :lane")
                .param("lane", lane)
                .query(Long.class)
                .optional()
                .orElse(0L);
    }

    /** Notes the last position about to be sent of the lane; the caller commits it on its own, before it sends. */
    public void recordSent(int lane, long position, Instant now) {
        jdbc.sql("""
                        INSERT INTO common.outbox_sent (lane, last_position, sent_at) VALUES (:lane, :position, :now)
                        ON CONFLICT (lane) DO UPDATE SET last_position = greatest(common.outbox_sent.last_position,
                            EXCLUDED.last_position), sent_at = EXCLUDED.sent_at""")
                .param("lane", lane)
                .param("position", position)
                .param("now", timestamp(now))
                .update();
    }

    /** Marks these events published, once Kafka confirmed every one of them. */
    public int markPublished(List<Long> positions, Instant now) {
        if (positions.isEmpty()) {
            return 0;
        }
        return jdbc.sql("""
                        UPDATE common.outbox SET published_at = greatest(:now, occurred_at)
                        WHERE position IN (:positions) AND published_at IS NULL""")
                .param("now", timestamp(now))
                .param("positions", positions)
                .update();
    }

    /** How many events wait to be published and since when the oldest of them. */
    public Status status() {
        return jdbc.sql("""
                        SELECT count(*) AS pending, min(occurred_at) AS oldest
                        FROM common.outbox WHERE published_at IS NULL""")
                .query((rs, row) -> new Status(rs.getLong("pending"), instant(rs, "oldest")))
                .single();
    }

    /** The oldest event of the topic that waits to be published, if any. */
    public Optional<Instant> oldestPending(String topic) {
        return jdbc.sql("""
                        SELECT min(occurred_at) AS oldest FROM common.outbox WHERE published_at IS NULL AND topic = :topic""")
                .param("topic", topic)
                .query((rs, row) -> Optional.ofNullable(instant(rs, "oldest")))
                .single();
    }

    /**
     * How many events of one type the outbox holds for each fact of an organization (ADR 115): the fact named by fields of
     * the event's body (such as {@code entryId} and {@code lineNumber}), joined by colons. A field may name the same value
     * under its current name and an earlier one, separated by a bar ({@code adjustmentId|resolutionId}): the first present
     * is taken, so events written before a field was renamed are still read (ADR 140). Read in the caller's transaction;
     * events purged after their retention are not here. Field names are of the bodies' schemas, never input.
     */
    public java.util.Map<String, Long> factCounts(
            UUID organizationId, String eventType, java.util.List<String> fields) {
        if (fields.isEmpty() || fields.stream().anyMatch(field -> !field.matches("[a-zA-Z]+(\\|[a-zA-Z]+)*"))) {
            throw new IllegalArgumentException("Fields of an event body are plain names");
        }
        // The names go in as parameters, like every value (ADR 168); the text holds only their places.
        StringBuilder sql = new StringBuilder("SELECT concat_ws(':'");
        java.util.Map<String, Object> params = new java.util.HashMap<>();
        params.put("organizationId", organizationId);
        params.put("eventType", eventType);
        for (int field = 0; field < fields.size(); field++) {
            String[] names = fields.get(field).split("\\|", -1);
            sql.append(", coalesce(");
            for (int name = 0; name < names.length; name++) {
                sql.append(name == 0 ? "" : ", ")
                        .append("o.message::jsonb -> 'data' ->> CAST(:field")
                        .append(field)
                        .append('_')
                        .append(name)
                        .append(" AS text)");
                params.put("field" + field + "_" + name, names[name]);
            }
            sql.append(')');
        }
        sql.append(") AS fact, count(*) AS events FROM common.outbox o"
                + " WHERE o.organization_id = :organizationId AND o.event_type = :eventType GROUP BY 1");
        java.util.Map<String, Long> counts = new java.util.HashMap<>();
        jdbc.sql(sql.toString())
                .params(params)
                .query((rs, row) -> counts.put(rs.getString("fact"), rs.getLong("events")))
                .list();
        return counts;
    }

    /**
     * Since when the facts of each topic have their events (ADR 115): a topic not named has them since its first fact. The
     * outbox began after some holds, payments and payouts had happened; those have no event.
     */
    public java.util.Map<String, Instant> coverage() {
        java.util.Map<String, Instant> since = new java.util.HashMap<>();
        jdbc.sql("SELECT topic, since FROM common.event_coverage")
                .query((rs, row) -> since.put(rs.getString("topic"), instant(rs, "since")))
                .list();
        return since;
    }

    /** What waits in the outbox of one topic for one organization: how many, and how many were published after an instant. */
    public record Flow(long unpublished, long publishedAfter) {}

    /**
     * Of one organization's events of a topic, those not published yet and those published after {@code after}: what may
     * not have reached a consumer whose lag was measured at that instant.
     */
    public Flow flow(UUID organizationId, String topic, Instant after) {
        return jdbc.sql("""
                        SELECT count(*) FILTER (WHERE published_at IS NULL) AS unpublished,
                               count(*) FILTER (WHERE published_at > :after) AS published_after
                        FROM common.outbox
                        WHERE organization_id = :organizationId AND topic = :topic
                            AND (published_at IS NULL OR published_at > :after)""")
                .param("organizationId", organizationId)
                .param("topic", topic)
                .param("after", timestamp(after))
                .query((rs, row) -> new Flow(rs.getLong("unpublished"), rs.getLong("published_after")))
                .single();
    }

    /** Deletes up to {@code limit} events published before {@code before}, oldest first. */
    public int purgePublished(Instant before, int limit) {
        return jdbc.sql("""
                        DELETE FROM common.outbox WHERE position IN (
                            SELECT position FROM common.outbox
                            WHERE published_at IS NOT NULL AND published_at < :before
                            ORDER BY published_at LIMIT :limit FOR UPDATE SKIP LOCKED)""")
                .param("before", timestamp(before))
                .param("limit", limit)
                .update();
    }

    private static Pending pending(ResultSet rs) throws SQLException {
        return new Pending(
                rs.getLong("position"),
                rs.getObject("event_id", UUID.class),
                rs.getString("topic"),
                rs.getString("event_type"),
                rs.getInt("schema_version"),
                rs.getObject("organization_id", UUID.class),
                rs.getObject("event_key", UUID.class),
                instant(rs, "occurred_at"),
                rs.getString("traceparent"),
                rs.getString("message"));
    }

    static OffsetDateTime timestamp(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }

    static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
