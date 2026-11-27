package com.iamcesarcuellar.ledger.payments.internal;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Each organization's participant identifier in the rail, written once. */
@Repository
public class ParticipantRepository {

    private final JdbcClient jdbc;

    public ParticipantRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<String> participantOf(UUID organizationId) {
        return jdbc.sql("SELECT participant_id FROM payments.rail_participants WHERE organization_id = :organizationId")
                .param("organizationId", organizationId)
                .query(String.class)
                .optional();
    }

    public Optional<UUID> organizationOf(String participantId) {
        return jdbc.sql("SELECT organization_id FROM payments.rail_participants WHERE participant_id = :participantId")
                .param("participantId", participantId)
                .query(UUID.class)
                .optional();
    }

    /** Records the enrollment; a concurrent one for the same organization finds this one, the same participant. */
    public void insert(UUID organizationId, String participantId, Instant now) {
        jdbc.sql("""
                        INSERT INTO payments.rail_participants (organization_id, participant_id, enrolled_at)
                        VALUES (:organizationId, :participantId, :now)
                        ON CONFLICT (organization_id) DO NOTHING""")
                .param("organizationId", organizationId)
                .param("participantId", participantId)
                .param("now", PaymentsSql.timestamp(now))
                .update();
    }
}
