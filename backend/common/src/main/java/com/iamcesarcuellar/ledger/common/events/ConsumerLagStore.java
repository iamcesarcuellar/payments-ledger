package com.iamcesarcuellar.ledger.common.events;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * How far behind each consumer is, as the worker measured it last (ADR 85): per consumer, topic and partition, the
 * offset it has committed and the end of the partition. The worker writes it every few seconds; the API reads it, so
 * that answering about the consumers never waits for Kafka.
 */
public class ConsumerLagStore {

    /** One partition of a topic a consumer reads, at the instant it was measured. */
    public record PartitionLag(
            String consumer, String topic, int partition, long committedOffset, long endOffset, Instant measuredAt) {

        public long lag() {
            return Math.max(0, endOffset - committedOffset);
        }
    }

    private final JdbcClient jdbc;
    private final NamedParameterJdbcTemplate batches;

    public ConsumerLagStore(JdbcClient jdbc, NamedParameterJdbcTemplate batches) {
        this.jdbc = jdbc;
        this.batches = batches;
    }

    /** Keeps the measurement of these partitions, replacing the one before. */
    public void record(List<PartitionLag> measured) {
        if (measured.isEmpty()) {
            return;
        }
        batches.batchUpdate(
                """
                        INSERT INTO common.consumer_lag (consumer, topic, topic_partition, committed_offset, end_offset,
                            measured_at)
                        VALUES (:consumer, :topic, :partition, :committed, :end, :measuredAt)
                        ON CONFLICT (consumer, topic, topic_partition) DO UPDATE SET committed_offset = EXCLUDED.committed_offset,
                            end_offset = EXCLUDED.end_offset, measured_at = EXCLUDED.measured_at""",
                measured.stream()
                        .map(lag -> new MapSqlParameterSource()
                                .addValue("consumer", lag.consumer())
                                .addValue("topic", lag.topic())
                                .addValue("partition", lag.partition())
                                .addValue("committed", Math.max(0, lag.committedOffset()))
                                .addValue("end", Math.max(0, lag.endOffset()))
                                .addValue("measuredAt", OffsetDateTime.ofInstant(lag.measuredAt(), ZoneOffset.UTC)))
                        .toArray(MapSqlParameterSource[]::new));
    }

    /** Every partition measured, by consumer, topic and partition. */
    public List<PartitionLag> all() {
        return jdbc.sql("""
                        SELECT consumer, topic, topic_partition, committed_offset, end_offset, measured_at
                        FROM common.consumer_lag ORDER BY consumer, topic, topic_partition""")
                .query((rs, row) -> new PartitionLag(
                        rs.getString("consumer"),
                        rs.getString("topic"),
                        rs.getInt("topic_partition"),
                        rs.getLong("committed_offset"),
                        rs.getLong("end_offset"),
                        OutboxStore.instant(rs, "measured_at")))
                .list();
    }
}
