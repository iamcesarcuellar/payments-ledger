package com.iamcesarcuellar.ledger.simulator.rail;

import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class ParticipantRepository {

    private static final String SELECT =
            "SELECT id, kind, name, reference, delivery_url, created_at FROM rail.participants ";

    private static final RowMapper<Participant> MAPPER = (rs, row) -> new Participant(
            rs.getString("id"),
            rs.getString("kind"),
            rs.getString("name"),
            rs.getString("reference"),
            rs.getString("delivery_url"),
            Sql.instant(rs, "created_at"));

    private final JdbcClient jdbc;

    public ParticipantRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Participant> all() {
        return jdbc.sql(SELECT + "ORDER BY id").query(MAPPER).list();
    }

    public Optional<Participant> find(String id) {
        return jdbc.sql(SELECT + "WHERE id = :id").param("id", id).query(MAPPER).optional();
    }

    /**
     * Enrolls a ledger organization once: the same reference finds its participant, and two enrollments at once
     * meet on the reference's unique index.
     */
    public Participant enroll(String reference, String name, String deliveryUrl) {
        jdbc.sql("""
                        INSERT INTO rail.participants (id, kind, name, reference, delivery_url)
                        VALUES (lpad(nextval('rail.participant_numbers')::text, 6, '0'), 'ledger', :name, :reference, :url)
                        ON CONFLICT (reference) DO NOTHING""")
                .param("name", name)
                .param("reference", reference)
                .param("url", deliveryUrl)
                .update();
        return jdbc.sql(SELECT + "WHERE reference = :reference")
                .param("reference", reference)
                .query(MAPPER)
                .single();
    }
}
