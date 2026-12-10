package com.iamcesarcuellar.ledger.common.invariants;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;

/**
 * Where the invariants keep what they found (ADR 115), in the common schema: which organization is being evaluated and
 * what the last evaluation covered of the outbox, the last result of every rule, and the history of failures, each with
 * the instant it began failing and the instant it recovered. Nothing here is ever deleted.
 */
public class InvariantStore {

    /** An evaluation already running in the organization: since when, and what asked for it. */
    public record Running(Instant since, String trigger) {}

    /** What the organization's last evaluation was: when it started and finished, and what asked for it. */
    public record LastEvaluation(Instant startedAt, Instant finishedAt, String trigger, Running running) {}

    private final JdbcClient jdbc;
    private final JsonMapper json;

    public InvariantStore(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /**
     * Takes the organization's evaluation, unless another one holds it and started after {@code staleBefore} (a process
     * that died while evaluating leaves it to be taken again). Committed at once: nothing waits for it.
     */
    Optional<Running> claim(UUID organizationId, String trigger, Instant now, Instant staleBefore) {
        jdbc.sql(
                        "INSERT INTO common.invariant_evaluations (organization_id) VALUES (:organizationId) ON CONFLICT DO NOTHING")
                .param("organizationId", organizationId)
                .update();
        int claimed = jdbc.sql("""
                        UPDATE common.invariant_evaluations SET running_since = :now, running_trigger = :trigger
                        WHERE organization_id = :organizationId AND (running_since IS NULL OR running_since < :staleBefore)""")
                .param("organizationId", organizationId)
                .param("now", timestamp(now))
                .param("trigger", trigger)
                .param("staleBefore", timestamp(staleBefore))
                .update();
        if (claimed == 1) {
            return Optional.empty();
        }
        Running running = last(organizationId).running();
        return Optional.of(running != null ? running : new Running(now, trigger));
    }

    /**
     * Lets go the evaluation that claimed the organization at {@code startedAt}: it finished (with the outbox position it
     * covered) or it was abandoned (position null). The claim is cleared only while it is still that evaluation's: one
     * whose claim lapsed and was taken by another leaves the newer claim alone, so that no third one starts beside it.
     */
    void release(UUID organizationId, Instant startedAt, Instant finishedAt, String trigger, Long position) {
        if (position == null) {
            jdbc.sql("""
                            UPDATE common.invariant_evaluations SET running_since = NULL, running_trigger = NULL
                            WHERE organization_id = :organizationId AND running_since = :startedAt""")
                    .param("organizationId", organizationId)
                    .param("startedAt", timestamp(startedAt))
                    .update();
            return;
        }
        jdbc.sql("""
                        UPDATE common.invariant_evaluations
                        SET running_since = CASE WHEN running_since = :startedAt THEN NULL ELSE running_since END,
                            running_trigger = CASE WHEN running_since = :startedAt THEN NULL ELSE running_trigger END,
                            started_at = :startedAt, finished_at = :finishedAt, trigger = :trigger,
                            activity_position = greatest(activity_position, :position)
                        WHERE organization_id = :organizationId""")
                .param("organizationId", organizationId)
                .param("startedAt", timestamp(startedAt))
                .param("finishedAt", timestamp(finishedAt))
                .param("trigger", trigger)
                .param("position", position)
                .update();
    }

    /** The newest position of the outbox: what an evaluation that starts now covers of the activity. */
    public long newestPosition() {
        return jdbc.sql("SELECT coalesce(max(position), 0) FROM common.outbox")
                .query(Long.class)
                .single();
    }

    /**
     * The organizations whose events in the outbox came after what their last evaluation covered, with the newest
     * position of each, looking only past {@code after}.
     */
    public Map<UUID, Long> organizationsWithActivity(long after) {
        Map<UUID, Long> found = new LinkedHashMap<>();
        jdbc.sql("""
                        SELECT o.organization_id, max(o.position) AS last
                        FROM common.outbox o
                        LEFT JOIN common.invariant_evaluations e ON e.organization_id = o.organization_id
                        WHERE o.position > :after
                        GROUP BY o.organization_id
                        HAVING max(o.position) > coalesce(max(e.activity_position), 0)
                        ORDER BY o.organization_id""")
                .param("after", after)
                .query((rs, row) -> found.put(rs.getObject("organization_id", UUID.class), rs.getLong("last")))
                .list();
        return found;
    }

    /**
     * The organizations whose last evaluation left a rule that fails or cannot be evaluated now: the job evaluates them
     * again even without new activity, because a later evaluation decides what could not be evaluated, and a failure may
     * end without activity (a reprocessed event, a repair).
     */
    public java.util.List<UUID> organizationsToEvaluateAgain() {
        return jdbc.sql("""
                        SELECT DISTINCT organization_id FROM common.invariant_results
                        WHERE status IN ('fails', 'not_evaluable') ORDER BY organization_id""").query(UUID.class).list();
    }

    /** The lowest position every evaluated organization has covered: where a job that starts again looks from. */
    public long lowestCovered() {
        return jdbc.sql("SELECT coalesce(min(activity_position), 0) FROM common.invariant_evaluations")
                .query(Long.class)
                .single();
    }

    public LastEvaluation last(UUID organizationId) {
        return jdbc.sql("""
                        SELECT started_at, finished_at, trigger, running_since, running_trigger
                        FROM common.invariant_evaluations WHERE organization_id = :organizationId""")
                .param("organizationId", organizationId)
                .query((rs, row) -> new LastEvaluation(
                        instant(rs, "started_at"),
                        instant(rs, "finished_at"),
                        rs.getString("trigger"),
                        rs.getTimestamp("running_since") == null
                                ? null
                                : new Running(instant(rs, "running_since"), rs.getString("running_trigger"))))
                .optional()
                .orElse(new LastEvaluation(null, null, null, null));
    }

    /**
     * Keeps each rule's result and, for a rule that fails, opens its failure or adds this evaluation to the one open; for
     * a rule that holds, closes the open failure at this instant. A rule that cannot be evaluated leaves its failure as it
     * is. Returns what changed: failures opened and recovered.
     */
    Changes record(
            UUID organizationId, List<InvariantResult> results, Instant at, java.util.function.Supplier<UUID> ids) {
        List<Invariant> opened = new ArrayList<>();
        List<Invariant> recovered = new ArrayList<>();
        for (InvariantResult result : results) {
            jdbc.sql("""
                            INSERT INTO common.invariant_results (organization_id, invariant, status, figures, examples, reason,
                                note, checked_since, evaluated_at, trigger)
                            VALUES (:organizationId, :invariant, :status, CAST(:figures AS jsonb), CAST(:examples AS jsonb),
                                :reason, :note, :checkedSince, :evaluatedAt, :trigger)
                            ON CONFLICT (organization_id, invariant) DO UPDATE SET status = EXCLUDED.status,
                                figures = EXCLUDED.figures, examples = EXCLUDED.examples, reason = EXCLUDED.reason,
                                note = EXCLUDED.note, checked_since = EXCLUDED.checked_since,
                                evaluated_at = EXCLUDED.evaluated_at, trigger = EXCLUDED.trigger""")
                    .param("organizationId", organizationId)
                    .param("invariant", result.invariant().code())
                    .param("status", result.status().code())
                    .param("figures", json.writeValueAsString(result.figures()))
                    .param("examples", json.writeValueAsString(result.examples()))
                    .param("reason", result.reason(), Types.VARCHAR)
                    .param("note", result.note(), Types.VARCHAR)
                    .param("checkedSince", timestamp(result.checkedSince()), Types.TIMESTAMP_WITH_TIMEZONE)
                    .param("evaluatedAt", timestamp(result.evaluatedAt()))
                    .param("trigger", result.trigger())
                    .update();
            if (result.status() == InvariantStatus.FAILS) {
                int seen = jdbc.sql("""
                                UPDATE common.invariant_failures
                                SET last_seen_at = :at, last_figures = CAST(:figures AS jsonb), examples = CAST(:examples AS jsonb),
                                    evaluations = evaluations + 1
                                WHERE organization_id = :organizationId AND invariant = :invariant AND recovered_at IS NULL""")
                        .param("organizationId", organizationId)
                        .param("invariant", result.invariant().code())
                        .param("at", timestamp(at))
                        .param("figures", json.writeValueAsString(result.figures()))
                        .param("examples", json.writeValueAsString(result.examples()))
                        .update();
                if (seen == 0) {
                    jdbc.sql("""
                                    INSERT INTO common.invariant_failures (id, organization_id, invariant, failing_since,
                                        last_seen_at, first_figures, last_figures, examples)
                                    VALUES (:id, :organizationId, :invariant, :at, :at, CAST(:figures AS jsonb),
                                        CAST(:figures AS jsonb), CAST(:examples AS jsonb))""")
                            .param("id", ids.get())
                            .param("organizationId", organizationId)
                            .param("invariant", result.invariant().code())
                            .param("at", timestamp(at))
                            .param("figures", json.writeValueAsString(result.figures()))
                            .param("examples", json.writeValueAsString(result.examples()))
                            .update();
                    opened.add(result.invariant());
                }
            } else if (result.status() == InvariantStatus.HOLDS) {
                int closed = jdbc.sql("""
                                UPDATE common.invariant_failures SET recovered_at = :at
                                WHERE organization_id = :organizationId AND invariant = :invariant AND recovered_at IS NULL""")
                        .param("organizationId", organizationId)
                        .param("invariant", result.invariant().code())
                        .param("at", timestamp(at))
                        .update();
                if (closed > 0) {
                    recovered.add(result.invariant());
                }
            }
        }
        return new Changes(opened, recovered);
    }

    /** Failures opened and recovered by one evaluation. */
    record Changes(List<Invariant> opened, List<Invariant> recovered) {}

    /** The last result of every rule the organization has had evaluated, in the order of the list. */
    public List<InvariantResult> results(UUID organizationId) {
        List<InvariantResult> found = jdbc.sql("""
                        SELECT invariant, status, figures, examples, reason, note, checked_since, evaluated_at, trigger
                        FROM common.invariant_results WHERE organization_id = :organizationId""")
                .param("organizationId", organizationId)
                .query((rs, row) -> Invariant.find(rs.getString("invariant"))
                        .map(invariant -> mapResult(invariant, rs))
                        .orElse(null))
                .list();
        return found.stream()
                .filter(java.util.Objects::nonNull)
                // The order the invariants are declared in, which is their natural order.
                .sorted(java.util.Comparator.comparing(InvariantResult::invariant))
                .toList();
    }

    /** The organization's failures, newest first: open ones and recovered ones. */
    public List<InvariantFailure> failures(UUID organizationId, int limit) {
        List<InvariantFailure> found = jdbc.sql("""
                        SELECT id, invariant, failing_since, last_seen_at, recovered_at, first_figures, last_figures, examples,
                               evaluations
                        FROM common.invariant_failures WHERE organization_id = :organizationId
                        ORDER BY id DESC LIMIT :limit""")
                .param("organizationId", organizationId)
                .param("limit", limit)
                .query((rs, row) -> {
                    Invariant invariant =
                            Invariant.find(rs.getString("invariant")).orElse(null);
                    if (invariant == null) {
                        return null;
                    }
                    return new InvariantFailure(
                            rs.getObject("id", UUID.class),
                            invariant,
                            instant(rs, "failing_since"),
                            instant(rs, "last_seen_at"),
                            instant(rs, "recovered_at"),
                            figures(rs.getString("first_figures")),
                            figures(rs.getString("last_figures")),
                            examples(rs.getString("examples")),
                            rs.getInt("evaluations"));
                })
                .list();
        return found.stream().filter(java.util.Objects::nonNull).toList();
    }

    /** How many organizations each rule fails in now, by the last result kept: for the gauges. */
    public Map<String, Long> failingByInvariant() {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (Invariant invariant : Invariant.values()) {
            counts.put(invariant.code(), 0L);
        }
        jdbc.sql("""
                        SELECT invariant, count(*) AS organizations FROM common.invariant_results WHERE status = 'fails'
                        GROUP BY invariant""")
                .query((rs, row) -> counts.put(rs.getString("invariant"), rs.getLong("organizations")))
                .list();
        return counts;
    }

    private InvariantResult mapResult(Invariant invariant, ResultSet rs) {
        try {
            return new InvariantResult(
                    invariant,
                    InvariantStatus.fromCode(rs.getString("status")),
                    figures(rs.getString("figures")),
                    examples(rs.getString("examples")),
                    rs.getString("reason"),
                    rs.getString("note"),
                    instant(rs, "checked_since"),
                    instant(rs, "evaluated_at"),
                    rs.getString("trigger"));
        } catch (SQLException failed) {
            throw new IllegalStateException(failed);
        }
    }

    /** The figures as kept, in the order of their names, so that two readings of the same figures are the same text. */
    private Map<String, Long> figures(String text) {
        Map<String, Long> figures = new java.util.TreeMap<>();
        if (text == null) {
            return figures;
        }
        Map<?, ?> read = json.readValue(text, Map.class);
        read.forEach((name, value) -> figures.put(String.valueOf(name), ((Number) value).longValue()));
        return figures;
    }

    private List<String> examples(String text) {
        if (text == null) {
            return List.of();
        }
        List<?> read = json.readValue(text, List.class);
        return read.stream().map(String::valueOf).toList();
    }

    static OffsetDateTime timestamp(Instant instant) {
        return instant == null ? null : OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
