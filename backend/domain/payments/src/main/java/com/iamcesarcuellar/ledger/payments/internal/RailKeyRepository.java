package com.iamcesarcuellar.ledger.payments.internal;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The key each organization shares with the rail, kept sealed (ADR 173, 174); written once, sealed again on rotation. */
@Repository
public class RailKeyRepository {

    /** The place of a sealed key, which its sealing names (ADR 173). */
    public static String place(UUID organizationId) {
        return "payments.rail_keys.signing_key:" + organizationId;
    }

    /** A participant's sealed key, with the organization it is sealed for. */
    public record SealedKey(UUID organizationId, String sealed) {}

    private final JdbcClient jdbc;

    public RailKeyRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<String> sealedKeyOf(UUID organizationId) {
        return jdbc.sql("SELECT signing_key FROM payments.rail_keys WHERE organization_id = :organizationId")
                .param("organizationId", organizationId)
                .query(String.class)
                .optional();
    }

    public Optional<SealedKey> sealedKeyOfParticipant(String participantId) {
        return jdbc.sql("""
                        SELECT k.organization_id, k.signing_key
                        FROM payments.rail_participants p
                        JOIN payments.rail_keys k ON k.organization_id = p.organization_id
                        WHERE p.participant_id = :participantId""")
                .param("participantId", participantId)
                .query((rs, row) ->
                        new SealedKey(rs.getObject("organization_id", UUID.class), rs.getString("signing_key")))
                .optional();
    }

    /** Keeps the organization's key; when two enrollments meet, the first one's stays and both use it. */
    public void insertIfAbsent(UUID organizationId, String sealed, Instant now) {
        jdbc.sql("""
                        INSERT INTO payments.rail_keys (organization_id, signing_key, created_at)
                        VALUES (:organizationId, :sealed, :now)
                        ON CONFLICT (organization_id) DO NOTHING""")
                .param("organizationId", organizationId)
                .param("sealed", sealed)
                .param("now", PaymentsSql.timestamp(now))
                .update();
    }
}
