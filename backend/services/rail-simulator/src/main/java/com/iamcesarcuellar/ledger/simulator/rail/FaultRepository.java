package com.iamcesarcuellar.ledger.simulator.rail;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** The fault switches, kept in the database so that they survive a restart. */
@Repository
public class FaultRepository {

    private static final RowMapper<Fault> MAPPER = (rs, row) -> new Fault(
            rs.getString("kind"),
            rs.getString("mode"),
            rs.getInt("seconds"),
            rs.getInt("copies"),
            Sql.instant(rs, "updated_at"));

    private final JdbcClient jdbc;

    public FaultRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<Fault> all() {
        List<Fault> faults = jdbc.sql("SELECT kind, mode, seconds, copies, updated_at FROM rail.faults")
                .query(MAPPER)
                .list();
        return Fault.KINDS.stream()
                .map(kind -> faults.stream()
                        .filter(fault -> fault.kind().equals(kind))
                        .findFirst()
                        .orElseThrow())
                .toList();
    }

    public void set(String kind, String mode, int seconds, int copies, Instant now) {
        jdbc.sql(
                        "UPDATE rail.faults SET mode = :mode, seconds = :seconds, copies = :copies, updated_at = :now WHERE kind = :kind")
                .param("kind", kind)
                .param("mode", mode)
                .param("seconds", seconds)
                .param("copies", copies)
                .param("now", Sql.timestamp(now))
                .update();
    }

    /**
     * Takes the faults switched on among {@code kinds} for one operation: a fault set for the next operation is
     * switched off as it is taken, so only one operation gets it even when several start at once.
     */
    @Transactional
    public AppliedFaults take(List<String> kinds, Instant now) {
        List<Fault> on = jdbc.sql("""
                        SELECT kind, mode, seconds, copies, updated_at FROM rail.faults
                        WHERE kind IN (:kinds) AND mode <> 'off' ORDER BY kind FOR UPDATE""").param("kinds", kinds).query(MAPPER).list();
        Map<String, Fault> taken = new LinkedHashMap<>();
        for (Fault fault : on) {
            taken.put(fault.kind(), fault);
            if ("next".equals(fault.mode())) {
                jdbc.sql("UPDATE rail.faults SET mode = 'off', updated_at = :now WHERE kind = :kind")
                        .param("kind", fault.kind())
                        .param("now", Sql.timestamp(now))
                        .update();
            }
        }
        return taken.isEmpty() ? AppliedFaults.NONE : new AppliedFaults(taken);
    }
}
