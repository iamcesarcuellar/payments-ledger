package com.iamcesarcuellar.ledger.simulator.rail;

import com.iamcesarcuellar.ledger.common.ids.Ids;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The key directory. One active key per type and value in the whole directory, held by a unique index. */
@Repository
public class DirectoryRepository {

    private static final String SELECT = """
            SELECT id, key_type, key_value, participant_id, account_reference, holder_name, merchant, status,
                   registered_at, cancelled_at
            FROM rail.directory_keys
            """;

    private static final RowMapper<DirectoryKey> MAPPER = (rs, row) -> new DirectoryKey(
            rs.getObject("id", java.util.UUID.class),
            rs.getString("key_type"),
            rs.getString("key_value"),
            rs.getString("participant_id"),
            rs.getString("account_reference"),
            rs.getString("holder_name"),
            rs.getBoolean("merchant"),
            rs.getString("status"),
            Sql.instant(rs, "registered_at"),
            Sql.instant(rs, "cancelled_at"));

    private final JdbcClient jdbc;

    public DirectoryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<DirectoryKey> active(String type, String value) {
        return jdbc.sql(SELECT + "WHERE key_type = :type AND key_value = :value AND status = 'active'")
                .param("type", type)
                .param("value", value)
                .query(MAPPER)
                .optional();
    }

    /** Newest first, of one participant or of all. */
    public List<DirectoryKey> list(String participantId, int limit) {
        return jdbc.sql(SELECT + (participantId == null ? "" : "WHERE participant_id = :participant ")
                        + "ORDER BY registered_at DESC, id DESC LIMIT :limit")
                .param("participant", participantId)
                .param("limit", limit)
                .query(MAPPER)
                .list();
    }

    /** Registers the key; false when another active key with that type and value is there. */
    public boolean register(
            String type,
            String value,
            String participantId,
            String accountReference,
            String holderName,
            boolean merchant,
            Instant now) {
        return jdbc.sql("""
                        INSERT INTO rail.directory_keys (id, key_type, key_value, participant_id, account_reference, holder_name,
                            merchant, status, registered_at)
                        VALUES (:id, :type, :value, :participant, :account, :holder, :merchant, 'active', :now)
                        ON CONFLICT (key_type, key_value) WHERE status = 'active' DO NOTHING""")
                        .param("id", Ids.newId(now))
                        .param("type", type)
                        .param("value", value)
                        .param("participant", participantId)
                        .param("account", accountReference)
                        .param("holder", holderName)
                        .param("merchant", merchant)
                        .param("now", Sql.timestamp(now))
                        .update()
                == 1;
    }

    /** Cancels the participant's active key with that type and value; false when it has none. */
    public boolean cancel(String type, String value, String participantId, Instant now) {
        return jdbc.sql("""
                        UPDATE rail.directory_keys SET status = 'cancelled', cancelled_at = :now
                        WHERE key_type = :type AND key_value = :value AND participant_id = :participant AND status = 'active'""")
                        .param("type", type)
                        .param("value", value)
                        .param("participant", participantId)
                        .param("now", Sql.timestamp(now))
                        .update()
                == 1;
    }
}
