package com.iamcesarcuellar.ledger.simulator.rail;

import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** What each participant received and sent in settled operations, moved in the transaction that settles them. */
@Repository
public class PositionRepository {

    /** A participant's totals in one currency; its net position is what it received minus what it sent. */
    public record Position(String participantId, String participantName, String currency, long received, long sent) {

        public long net() {
            return received - sent;
        }
    }

    private final JdbcClient jdbc;

    public PositionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Moves {@code amount} from the payer's position to the payee's, in participant order so that two settlements
     * between the same participants never wait for each other in a cycle.
     */
    public void move(String from, String to, String currency, long amount) {
        boolean fromFirst = from.compareTo(to) < 0;
        add(fromFirst ? from : to, currency, fromFirst ? 0 : amount, fromFirst ? amount : 0);
        add(fromFirst ? to : from, currency, fromFirst ? amount : 0, fromFirst ? 0 : amount);
    }

    private void add(String participantId, String currency, long received, long sent) {
        jdbc.sql("""
                        INSERT INTO rail.positions (participant_id, currency, received, sent, updated_at)
                        VALUES (:participant, :currency, :received, :sent, clock_timestamp())
                        ON CONFLICT (participant_id, currency) DO UPDATE
                            SET received = rail.positions.received + EXCLUDED.received,
                                sent = rail.positions.sent + EXCLUDED.sent, updated_at = EXCLUDED.updated_at""")
                .param("participant", participantId)
                .param("currency", currency)
                .param("received", received)
                .param("sent", sent)
                .update();
    }

    public List<Position> all() {
        return jdbc.sql("""
                        SELECT p.participant_id, r.name, p.currency, p.received, p.sent FROM rail.positions p
                        JOIN rail.participants r ON r.id = p.participant_id ORDER BY p.participant_id, p.currency""")
                .query((rs, row) -> new Position(
                        rs.getString("participant_id"),
                        rs.getString("name"),
                        rs.getString("currency"),
                        rs.getLong("received"),
                        rs.getLong("sent")))
                .list();
    }
}
