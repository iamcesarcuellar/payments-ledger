package com.iamcesarcuellar.ledger.ledger.projection;

import com.iamcesarcuellar.ledger.ledger.projection.MovementRepository.Movement;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import javax.sql.DataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * What an account's statement reads from the movements projection (ADR 104), oldest first: a page after a movement, the
 * balance before a movement, and every movement of a period streamed a few hundred rows at a time, so that a long CSV
 * never sits whole in memory.
 */
@Repository
class StatementRepository {

    private static final String COLUMNS = """
            SELECT entry_id, line_no, side, amount, currency, entry_kind, origin_type, origin_id, reverses_entry_id,
                   recorded_at
            FROM ledger.movements
            WHERE account_id = :accountId AND entry_id >= :fromId AND entry_id < :toId""";

    private final NamedParameterJdbcTemplate jdbc;

    StatementRepository(DataSource dataSource) {
        JdbcTemplate template = new JdbcTemplate(dataSource);
        template.setFetchSize(500);
        this.jdbc = new NamedParameterJdbcTemplate(template);
    }

    /** One page of the period's movements, oldest first, after (afterEntry, afterLine) when given. */
    List<Movement> page(UUID accountId, UUID fromId, UUID toId, UUID afterEntry, Integer afterLine, int limit) {
        Map<String, Object> params = new HashMap<>();
        params.put("accountId", accountId);
        params.put("fromId", fromId);
        params.put("toId", toId);
        params.put("limit", limit);
        String after = "";
        if (afterEntry != null) {
            after = " AND (entry_id, line_no) > (:afterEntry, :afterLine)";
            params.put("afterEntry", afterEntry);
            params.put("afterLine", afterLine);
        }
        List<Movement> rows = new ArrayList<>();
        jdbc.query(COLUMNS + after + " ORDER BY entry_id, line_no LIMIT :limit", params, rs -> {
            rows.add(movement(rs));
        });
        return rows;
    }

    /** The account's balance on its normal side counting every movement before (entryId, lineNumber). */
    long balanceBefore(UUID accountId, String normalSide, UUID entryId, int lineNumber) {
        Long balance = jdbc.queryForObject(
                """
                        SELECT coalesce(sum(CASE WHEN side = :normalSide THEN amount ELSE -amount END), 0)
                        FROM ledger.movements
                        WHERE account_id = :accountId AND (entry_id, line_no) < (:entryId, :lineNo)""",
                Map.of("normalSide", normalSide, "accountId", accountId, "entryId", entryId, "lineNo", lineNumber),
                Long.class);
        return balance == null ? 0 : balance;
    }

    /** Every movement of the period, oldest first, handed over one at a time as the rows arrive. */
    void stream(UUID accountId, UUID fromId, UUID toId, Consumer<Movement> each) {
        jdbc.query(
                COLUMNS + " ORDER BY entry_id, line_no",
                Map.of("accountId", accountId, "fromId", fromId, "toId", toId),
                rs -> {
                    each.accept(movement(rs));
                });
    }

    private static Movement movement(java.sql.ResultSet rs) throws java.sql.SQLException {
        OffsetDateTime recorded = rs.getObject("recorded_at", OffsetDateTime.class);
        Instant recordedAt = recorded == null ? null : recorded.toInstant();
        return new Movement(
                rs.getObject("entry_id", UUID.class),
                rs.getInt("line_no"),
                rs.getString("side"),
                rs.getLong("amount"),
                rs.getString("currency"),
                rs.getString("entry_kind"),
                rs.getString("origin_type"),
                rs.getObject("origin_id", UUID.class),
                rs.getObject("reverses_entry_id", UUID.class),
                recordedAt);
    }
}
