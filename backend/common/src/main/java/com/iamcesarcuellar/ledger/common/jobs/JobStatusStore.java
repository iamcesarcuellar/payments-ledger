package com.iamcesarcuellar.ledger.common.jobs;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;

/**
 * The background jobs as the worker last measured them (ADR 116), one row per job in the common schema: whether it is
 * switched on, when it last finished well and last failed, what it has pending and since when, and the instant of the
 * measurement, so that a reader can tell a measurement that is no longer fresh (with the worker down, for instance).
 */
public class JobStatusStore {

    /** One job as measured. */
    public record JobStatus(
            String job,
            boolean enabled,
            Instant lastSucceededAt,
            Instant lastFailedAt,
            String lastFailure,
            long pending,
            Instant oldestPendingAt,
            Map<String, Long> details,
            Instant measuredAt) {}

    private final JdbcClient jdbc;
    private final JsonMapper json;

    public JobStatusStore(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /** Keeps the measurement of a job, replacing the one before; a run's instants never go back. */
    public void record(JobStatus status) {
        jdbc.sql("""
                        INSERT INTO common.job_status (job, enabled, last_succeeded_at, last_failed_at, last_failure, pending,
                            oldest_pending_at, details, measured_at)
                        VALUES (:job, :enabled, :succeeded, :failed, :failure, :pending, :oldest, CAST(:details AS jsonb),
                            :measuredAt)
                        ON CONFLICT (job) DO UPDATE SET enabled = EXCLUDED.enabled,
                            last_succeeded_at = coalesce(EXCLUDED.last_succeeded_at, common.job_status.last_succeeded_at),
                            last_failed_at = coalesce(EXCLUDED.last_failed_at, common.job_status.last_failed_at),
                            last_failure = coalesce(EXCLUDED.last_failure, common.job_status.last_failure),
                            pending = EXCLUDED.pending, oldest_pending_at = EXCLUDED.oldest_pending_at,
                            details = EXCLUDED.details, measured_at = EXCLUDED.measured_at""")
                .param("job", status.job())
                .param("enabled", status.enabled())
                .param("succeeded", timestamp(status.lastSucceededAt()), Types.TIMESTAMP_WITH_TIMEZONE)
                .param("failed", timestamp(status.lastFailedAt()), Types.TIMESTAMP_WITH_TIMEZONE)
                .param("failure", status.lastFailure(), Types.VARCHAR)
                .param("pending", status.pending())
                .param("oldest", timestamp(status.oldestPendingAt()), Types.TIMESTAMP_WITH_TIMEZONE)
                .param("details", json.writeValueAsString(status.details()))
                .param("measuredAt", timestamp(status.measuredAt()))
                .update();
    }

    /** Every job measured, by name. */
    public List<JobStatus> all() {
        return jdbc.sql("""
                        SELECT job, enabled, last_succeeded_at, last_failed_at, last_failure, pending, oldest_pending_at, details,
                               measured_at
                        FROM common.job_status ORDER BY job""")
                .query((rs, row) -> new JobStatus(
                        rs.getString("job"),
                        rs.getBoolean("enabled"),
                        instant(rs, "last_succeeded_at"),
                        instant(rs, "last_failed_at"),
                        rs.getString("last_failure"),
                        rs.getLong("pending"),
                        instant(rs, "oldest_pending_at"),
                        details(rs.getString("details")),
                        instant(rs, "measured_at")))
                .list();
    }

    private Map<String, Long> details(String text) {
        Map<String, Long> details = new LinkedHashMap<>();
        if (text != null) {
            Map<?, ?> read = json.readValue(text, Map.class);
            read.forEach((name, value) -> details.put(String.valueOf(name), ((Number) value).longValue()));
        }
        return details;
    }

    private static OffsetDateTime timestamp(Instant instant) {
        return instant == null ? null : OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
