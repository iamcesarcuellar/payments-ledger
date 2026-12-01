package com.iamcesarcuellar.ledger.ledger.internal;

import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.ledger.Entry;
import com.iamcesarcuellar.ledger.ledger.EntryKind;
import com.iamcesarcuellar.ledger.ledger.Line;
import com.iamcesarcuellar.ledger.ledger.NewLine;
import com.iamcesarcuellar.ledger.ledger.Origin;
import com.iamcesarcuellar.ledger.ledger.Side;
import com.iamcesarcuellar.ledger.ledger.internal.EntrySummary.CurrencyAmount;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Journal entries, their lines and the deltas they leave, in explicit SQL. Rows are only ever
 * inserted: the database refuses every update and delete (ADR 21). Every query is scoped to one
 * organization.
 */
@Repository
public class EntryRepository {

    private static final String SELECT = """
            SELECT e.id, e.organization_id, e.kind, e.description, e.line_count, e.recorded_at, e.recorded_by,
                   e.origin_type, e.origin_id, e.reverses_entry_id, r.id AS reversed_by, s.seal_number
            FROM ledger.entries e
            LEFT JOIN ledger.entries r ON r.reverses_entry_id = e.id
            LEFT JOIN ledger.sealed_entries s ON s.entry_id = e.id
            """;

    private final JdbcClient jdbc;
    private final NamedParameterJdbcTemplate batches;

    public EntryRepository(JdbcClient jdbc, NamedParameterJdbcTemplate batches) {
        this.jdbc = jdbc;
        this.batches = batches;
    }

    /** A line about to be written, with its number in the entry. */
    record NumberedLine(int number, NewLine line) {}

    /** An entry's row, without its lines, and the seal that holds it (null while it waits for one). */
    private record Header(Entry entry, int lineCount, Long sealNumber) {}

    void insertEntry(
            UUID entryId,
            UUID organizationId,
            EntryKind kind,
            String description,
            int lineCount,
            Instant recordedAt,
            UUID recordedBy,
            Origin origin,
            UUID reverses) {
        jdbc.sql("""
                        INSERT INTO ledger.entries (id, organization_id, kind, description, line_count, recorded_at,
                            recorded_by, origin_type, origin_id, reverses_entry_id)
                        VALUES (:id, :organizationId, :kind, :description, :lineCount, :recordedAt, :recordedBy,
                            :originType, :originId, :reverses)""")
                .param("id", entryId)
                .param("organizationId", organizationId)
                .param("kind", kind.code())
                .param("description", description)
                .param("lineCount", lineCount)
                .param("recordedAt", LedgerSql.timestamp(recordedAt))
                .param("recordedBy", recordedBy)
                .param("originType", origin == null ? null : origin.type(), Types.VARCHAR)
                .param("originId", origin == null ? null : origin.id(), Types.OTHER)
                .param("reverses", reverses, Types.OTHER)
                .update();
    }

    void insertLines(UUID entryId, UUID organizationId, int lineCount, List<NumberedLine> lines) {
        batches.batchUpdate(
                """
                        INSERT INTO ledger.entry_lines (entry_id, line_no, organization_id, line_count, account_id, currency,
                            side, amount)
                        VALUES (:entryId, :number, :organizationId, :lineCount, :accountId, :currency, :side, :amount)""",
                lines.stream()
                        .map(numbered -> new MapSqlParameterSource()
                                .addValue("entryId", entryId)
                                .addValue("number", numbered.number())
                                .addValue("organizationId", organizationId)
                                .addValue("lineCount", lineCount)
                                .addValue("accountId", numbered.line().accountId())
                                .addValue("currency", numbered.line().currency())
                                .addValue("side", numbered.line().side().code())
                                .addValue("amount", numbered.line().amount()))
                        .toArray(MapSqlParameterSource[]::new));
    }

    /** Deltas of the lines whose balance is not updated in place, for the folding job (ADR 22). */
    void insertDeltas(UUID entryId, List<NumberedLine> lines, Instant now) {
        if (lines.isEmpty()) {
            return;
        }
        batches.batchUpdate(
                """
                        INSERT INTO ledger.balance_deltas (entry_id, line_no, account_id, side, amount, created_at)
                        VALUES (:entryId, :number, :accountId, :side, :amount, :now)""",
                lines.stream()
                        .map(numbered -> new MapSqlParameterSource()
                                .addValue("entryId", entryId)
                                .addValue("number", numbered.number())
                                .addValue("accountId", numbered.line().accountId())
                                .addValue("side", numbered.line().side().code())
                                .addValue("amount", numbered.line().amount())
                                .addValue("now", LedgerSql.timestamp(now)))
                        .toArray(MapSqlParameterSource[]::new));
    }

    Optional<Entry> find(UUID organizationId, UUID entryId) {
        return jdbc.sql(SELECT + "WHERE e.organization_id = :organizationId AND e.id = :id")
                .param("organizationId", organizationId)
                .param("id", entryId)
                .query((rs, row) -> header(rs))
                .optional()
                .map(Header::entry)
                .map(found -> new Entry(
                        found.id(),
                        found.organizationId(),
                        found.kind(),
                        found.description(),
                        found.recordedAt(),
                        found.recordedBy(),
                        found.origin(),
                        found.reverses(),
                        found.reversedBy(),
                        lines(found.id())));
    }

    /** The number of the seal that holds the entry, if one does. */
    Long sealOf(UUID entryId) {
        return jdbc.sql("SELECT seal_number FROM ledger.sealed_entries WHERE entry_id = :entryId")
                .param("entryId", entryId)
                .query(Long.class)
                .optional()
                .orElse(null);
    }

    /**
     * The organization's entries that come from any of these operations, with their lines, in the order they were
     * recorded: the trail of an operation (ADR 118). Each with the seal that holds it, in {@code seals}.
     */
    List<Entry> byOrigins(UUID organizationId, List<Origin> origins, Map<UUID, Long> seals) {
        if (origins.isEmpty()) {
            return List.of();
        }
        StringBuilder sql = new StringBuilder(SELECT).append("WHERE e.organization_id = :organizationId AND (");
        Map<String, Object> params = new HashMap<>();
        params.put("organizationId", organizationId);
        for (int i = 0; i < origins.size(); i++) {
            sql.append(i == 0 ? "" : " OR ")
                    .append("(e.origin_type = :type")
                    .append(i)
                    .append(" AND e.origin_id = :id")
                    .append(i)
                    .append(')');
            params.put("type" + i, origins.get(i).type());
            params.put("id" + i, origins.get(i).id());
        }
        sql.append(") ORDER BY e.id");
        List<Header> headers = jdbc.sql(sql.toString())
                .params(params)
                .query((rs, row) -> header(rs))
                .list();
        List<Entry> found = new ArrayList<>(headers.size());
        for (Header header : headers) {
            Entry entry = header.entry();
            seals.put(entry.id(), header.sealNumber());
            found.add(new Entry(
                    entry.id(),
                    entry.organizationId(),
                    entry.kind(),
                    entry.description(),
                    entry.recordedAt(),
                    entry.recordedBy(),
                    entry.origin(),
                    entry.reverses(),
                    entry.reversedBy(),
                    lines(entry.id())));
        }
        return found;
    }

    private List<Line> lines(UUID entryId) {
        return jdbc.sql("""
                        SELECT line_no, account_id, side, amount, currency FROM ledger.entry_lines
                        WHERE entry_id = :entryId ORDER BY line_no""")
                .param("entryId", entryId)
                .query((rs, row) -> new Line(
                        rs.getInt("line_no"),
                        rs.getObject("account_id", UUID.class),
                        Side.fromCode(rs.getString("side")),
                        rs.getLong("amount"),
                        rs.getString("currency")))
                .list();
    }

    /**
     * One page of entries, newest first, starting after the entry {@code after} (when given). The
     * identifier is time-ordered and carries the recording instant, so a date range is a range of
     * identifiers.
     */
    List<EntrySummary> page(UUID organizationId, EntryFilter filter, UUID after, int limit) {
        StringBuilder sql = new StringBuilder(SELECT).append("WHERE e.organization_id = :organizationId");
        Map<String, Object> params = new HashMap<>();
        params.put("organizationId", organizationId);
        if (filter.kind() != null) {
            sql.append(" AND e.kind = :kind");
            params.put("kind", filter.kind().code());
        }
        if (filter.from() != null) {
            sql.append(" AND e.id >= :fromId");
            params.put("fromId", Ids.lowestAt(filter.from()));
        }
        if (filter.to() != null) {
            sql.append(" AND e.id < :toId");
            params.put("toId", Ids.lowestAt(filter.to()));
        }
        if (filter.accountId() != null) {
            sql.append(" AND e.id IN (SELECT l.entry_id FROM ledger.entry_lines l WHERE l.account_id = :accountId)");
            params.put("accountId", filter.accountId());
        }
        if (filter.originType() != null) {
            sql.append(" AND e.origin_type = :originType");
            params.put("originType", filter.originType());
        }
        if (filter.originId() != null) {
            sql.append(" AND e.origin_id = :originId");
            params.put("originId", filter.originId());
        }
        if (filter.recordedByKind() != null) {
            switch (filter.recordedByKind()) {
                case SYSTEM -> sql.append(" AND e.recorded_by = '00000000-0000-0000-0000-000000000000'");
                case TOKEN -> sql.append(" AND uuid_extract_version(e.recorded_by) = 8");
                case PERSON ->
                    sql.append(" AND e.recorded_by <> '00000000-0000-0000-0000-000000000000'"
                            + " AND uuid_extract_version(e.recorded_by) <> 8");
            }
        }
        if (filter.recordedBy() != null) {
            sql.append(" AND e.recorded_by = :recordedBy");
            params.put("recordedBy", filter.recordedBy());
        }
        if (after != null) {
            sql.append(" AND e.id < :after");
            params.put("after", after);
        }
        sql.append(" ORDER BY e.id DESC LIMIT :limit");
        params.put("limit", limit);
        List<Header> headers = jdbc.sql(sql.toString())
                .params(params)
                .query((rs, row) -> header(rs))
                .list();
        Map<UUID, List<CurrencyAmount>> totals =
                totals(headers.stream().map(header -> header.entry().id()).toList());
        List<EntrySummary> page = new ArrayList<>(headers.size());
        for (Header header : headers) {
            Entry entry = header.entry();
            page.add(new EntrySummary(
                    entry.id(),
                    entry.kind(),
                    entry.description(),
                    entry.recordedAt(),
                    entry.recordedBy(),
                    entry.origin(),
                    entry.reverses(),
                    entry.reversedBy(),
                    header.lineCount(),
                    totals.getOrDefault(entry.id(), List.of()),
                    header.sealNumber()));
        }
        return page;
    }

    /** The debits of each entry per currency: what it moves, as each currency balances on its own. */
    Map<UUID, List<CurrencyAmount>> totals(List<UUID> entryIds) {
        Map<UUID, List<CurrencyAmount>> totals = new HashMap<>();
        if (entryIds.isEmpty()) {
            return totals;
        }
        jdbc.sql("""
                        SELECT entry_id, currency, sum(amount) AS amount FROM ledger.entry_lines
                        WHERE entry_id IN (:ids) AND side = 'debit'
                        GROUP BY entry_id, currency ORDER BY entry_id, currency""").param("ids", entryIds).query((RowCallbackHandler)
                rs -> totals.computeIfAbsent(rs.getObject("entry_id", UUID.class), id -> new ArrayList<>())
                        .add(new CurrencyAmount(rs.getString("currency"), rs.getLong("amount"))));
        return totals;
    }

    private static Header header(ResultSet rs) throws SQLException {
        String originType = rs.getString("origin_type");
        Entry entry = new Entry(
                rs.getObject("id", UUID.class),
                rs.getObject("organization_id", UUID.class),
                EntryKind.fromCode(rs.getString("kind")),
                rs.getString("description"),
                LedgerSql.instant(rs, "recorded_at"),
                rs.getObject("recorded_by", UUID.class),
                originType == null ? null : new Origin(originType, rs.getObject("origin_id", UUID.class)),
                rs.getObject("reverses_entry_id", UUID.class),
                rs.getObject("reversed_by", UUID.class),
                List.of());
        return new Header(entry, rs.getInt("line_count"), rs.getObject("seal_number", Long.class));
    }
}
