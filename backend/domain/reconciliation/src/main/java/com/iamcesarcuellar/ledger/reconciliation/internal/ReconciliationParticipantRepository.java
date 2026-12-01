package com.iamcesarcuellar.ledger.reconciliation.internal;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Each organization enrolled in the rail as reconciliation knows it, in explicit SQL: its participant, its clearing
 * account and its cursor in the mailbox. Its row is the organization's reconciliation lock (ADR 99).
 */
@Repository
public class ReconciliationParticipantRepository {

    /** An organization's place in the rail's mailbox, with its participant and its rail clearing account. */
    public record Participant(
            UUID organizationId, String participantId, UUID clearingAccount, long lastSequence, Instant polledAt) {}

    private static final String SELECT = """
            SELECT organization_id, participant_id, clearing_account, last_sequence, polled_at
            FROM reconciliation.participants
            """;

    private static final RowMapper<Participant> MAPPER = (rs, row) -> new Participant(
            rs.getObject("organization_id", UUID.class),
            rs.getString("participant_id"),
            rs.getObject("clearing_account", UUID.class),
            rs.getLong("last_sequence"),
            ReconciliationSql.instant(rs, "polled_at"));

    private final JdbcClient jdbc;

    public ReconciliationParticipantRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Starts reading the organization's mailbox from its beginning, once. */
    void ensure(UUID organizationId, String participantId, UUID clearingAccount, Instant now) {
        jdbc.sql("""
                        INSERT INTO reconciliation.participants (organization_id, participant_id, clearing_account,
                            last_sequence, created_at, updated_at)
                        VALUES (:organizationId, :participantId, :clearing, 0, :now, :now)
                        ON CONFLICT (organization_id) DO NOTHING""")
                .param("organizationId", organizationId)
                .param("participantId", participantId)
                .param("clearing", clearingAccount)
                .param("now", ReconciliationSql.timestamp(now))
                .update();
    }

    public Optional<Participant> find(UUID organizationId) {
        return jdbc.sql(SELECT + "WHERE organization_id = :organizationId")
                .param("organizationId", organizationId)
                .query(MAPPER)
                .optional();
    }

    /** The organization's row, locked until the caller's transaction ends: its reconciliation is serialized on it. */
    Optional<Participant> lock(UUID organizationId) {
        return jdbc.sql(SELECT + "WHERE organization_id = :organizationId FOR UPDATE")
                .param("organizationId", organizationId)
                .query(MAPPER)
                .optional();
    }

    List<Participant> all() {
        return jdbc.sql(SELECT + "ORDER BY organization_id").query(MAPPER).list();
    }

    void advance(UUID organizationId, long sequence, Instant now) {
        jdbc.sql("""
                        UPDATE reconciliation.participants SET last_sequence = greatest(last_sequence, :sequence),
                            polled_at = :now, updated_at = :now
                        WHERE organization_id = :organizationId""")
                .param("organizationId", organizationId)
                .param("sequence", sequence)
                .param("now", ReconciliationSql.timestamp(now))
                .update();
    }

    void polled(UUID organizationId, Instant now) {
        jdbc.sql(
                        "UPDATE reconciliation.participants SET polled_at = :now, updated_at = :now WHERE organization_id = :organizationId")
                .param("organizationId", organizationId)
                .param("now", ReconciliationSql.timestamp(now))
                .update();
    }
}
