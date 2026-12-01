package com.iamcesarcuellar.ledger.ledger.internal;

import com.iamcesarcuellar.ledger.ledger.internal.CanonicalForm.SealedEntry;
import com.iamcesarcuellar.ledger.ledger.internal.CanonicalForm.SealedLine;
import com.iamcesarcuellar.ledger.ledger.internal.CanonicalForm.Total;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The sealed ledger in explicit SQL (ADR 106, 107). Entries and lines are only read, never locked; the one lock is the
 * organization's chain head, taken by sealers alone. Every statement names the ledger schema.
 */
@Repository
public class SealRepository {

    /** The head of an organization's chain: its last seal, or number 0 when it has none. */
    public record Head(long lastNumber, byte[] lastSha256, Instant lastSealedAt) {}

    /** A seal as it is stored, its list of entries and their digests included. */
    public record StoredSeal(
            UUID organizationId,
            long number,
            Long previousNumber,
            byte[] previousSha256,
            int formatVersion,
            Instant sealedAt,
            UUID sealedBy,
            int entryCount,
            int lineCount,
            UUID firstEntryId,
            UUID lastEntryId,
            List<UUID> entryIds,
            byte[] entryDigests,
            byte[] entriesSha256,
            byte[] chainSha256) {}

    /** How many entries wait for a seal, their lines, and the oldest's instant. */
    public record Waiting(long entries, long lines, Instant oldest) {}

    private static final String ENTRY_COLUMNS = """
            e.id, e.organization_id, e.kind, e.description, e.line_count, e.recorded_at, e.recorded_by, e.origin_type,
            e.origin_id, e.reverses_entry_id""";

    private static final String SEAL_COLUMNS = """
            s.organization_id, s.number, s.previous_number, s.previous_sha256, s.format_version, s.sealed_at, s.sealed_by,
            s.entry_count, s.line_count, s.first_entry_id, s.last_entry_id, array_to_string(s.entry_ids, ',') AS entry_ids,
            s.entry_digests, s.entries_sha256, s.chain_sha256""";

    private final JdbcClient jdbc;

    public SealRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Makes sure the organization has a chain head to lock; a head that exists is left as it is. */
    void ensureChain(UUID organizationId) {
        jdbc.sql("INSERT INTO ledger.seal_chains (organization_id) VALUES (:organizationId) ON CONFLICT DO NOTHING")
                .param("organizationId", organizationId)
                .update();
    }

    /** Locks the organization's chain head: sealers of one organization take turns here, and only here. */
    Head lockChain(UUID organizationId) {
        return jdbc.sql("""
                        SELECT last_number, last_chain_sha256, last_sealed_at FROM ledger.seal_chains
                        WHERE organization_id = :organizationId FOR UPDATE""")
                .param("organizationId", organizationId)
                .query((rs, row) -> new Head(
                        rs.getLong("last_number"), rs.getBytes("last_chain_sha256"), instant(rs, "last_sealed_at")))
                .single();
    }

    Optional<Head> head(UUID organizationId) {
        return jdbc.sql("""
                        SELECT last_number, last_chain_sha256, last_sealed_at FROM ledger.seal_chains
                        WHERE organization_id = :organizationId""")
                .param("organizationId", organizationId)
                .query((rs, row) -> new Head(
                        rs.getLong("last_number"), rs.getBytes("last_chain_sha256"), instant(rs, "last_sealed_at")))
                .optional();
    }

    /**
     * The organization's entries that no seal holds and that this statement sees, oldest identifier first, at most
     * {@code limit}, each with its lines. No lock is taken: entries never change.
     */
    List<SealedEntry> unsealed(UUID organizationId, int limit) {
        List<SealedEntry> heads = jdbc.sql("SELECT " + ENTRY_COLUMNS + """

                         FROM ledger.entries e
                        WHERE e.organization_id = :organizationId
                            AND NOT EXISTS (SELECT 1 FROM ledger.sealed_entries s WHERE s.entry_id = e.id)
                        ORDER BY e.id
                        LIMIT :limit""")
                .param("organizationId", organizationId)
                .param("limit", limit)
                .query((rs, row) -> entry(rs, List.of()))
                .list();
        return withLines(heads);
    }

    /** These entries as they are now, with their lines; an identifier with no entry is left out. */
    Map<UUID, SealedEntry> entries(Collection<UUID> entryIds) {
        if (entryIds.isEmpty()) {
            return Map.of();
        }
        List<SealedEntry> heads = jdbc.sql("SELECT " + ENTRY_COLUMNS + " FROM ledger.entries e WHERE e.id IN (:ids)")
                .param("ids", List.copyOf(entryIds))
                .query((rs, row) -> entry(rs, List.of()))
                .list();
        Map<UUID, SealedEntry> found = new HashMap<>();
        withLines(heads).forEach(entry -> found.put(entry.id(), entry));
        return found;
    }

    private List<SealedEntry> withLines(List<SealedEntry> heads) {
        if (heads.isEmpty()) {
            return heads;
        }
        Map<UUID, List<SealedLine>> lines = new HashMap<>();
        jdbc.sql("""
                        SELECT entry_id, line_no, account_id, currency, side, amount FROM ledger.entry_lines
                        WHERE entry_id IN (:ids) ORDER BY entry_id, line_no""")
                .param("ids", heads.stream().map(SealedEntry::id).toList())
                .query((rs, row) -> {
                    lines.computeIfAbsent(rs.getObject("entry_id", UUID.class), id -> new ArrayList<>())
                            .add(new SealedLine(
                                    rs.getInt("line_no"),
                                    rs.getObject("account_id", UUID.class),
                                    rs.getString("currency"),
                                    rs.getString("side"),
                                    rs.getLong("amount")));
                    return null;
                })
                .list();
        List<SealedEntry> complete = new ArrayList<>(heads.size());
        for (SealedEntry head : heads) {
            complete.add(new SealedEntry(
                    head.id(),
                    head.organizationId(),
                    head.kind(),
                    head.description(),
                    head.lineCount(),
                    head.recordedAt(),
                    head.recordedBy(),
                    head.originType(),
                    head.originId(),
                    head.reverses(),
                    List.copyOf(lines.getOrDefault(head.id(), List.of()))));
        }
        return complete;
    }

    void insertSeal(
            UUID organizationId,
            long number,
            byte[] previousSha256,
            Instant sealedAt,
            UUID sealedBy,
            int entryCount,
            int lineCount,
            List<UUID> entryIds,
            byte[] entryDigests,
            byte[] entriesSha256,
            byte[] chainSha256) {
        jdbc.sql("""
                        INSERT INTO ledger.seals (organization_id, number, previous_number, previous_sha256, format_version,
                            sealed_at, sealed_by, entry_count, line_count, first_entry_id, last_entry_id, entry_ids,
                            entry_digests, entries_sha256, chain_sha256)
                        VALUES (:organizationId, :number, :previousNumber, :previousSha256, :formatVersion, :sealedAt,
                            :sealedBy, :entryCount, :lineCount, :firstEntryId, :lastEntryId, CAST(:entryIds AS uuid[]),
                            :entryDigests, :entriesSha256, :chainSha256)""")
                .param("organizationId", organizationId)
                .param("number", number)
                .param("previousNumber", number == 1 ? null : number - 1, Types.BIGINT)
                .param("previousSha256", previousSha256, Types.BINARY)
                .param("formatVersion", CanonicalForm.VERSION)
                .param("sealedAt", timestamp(sealedAt))
                .param("sealedBy", sealedBy)
                .param("entryCount", entryCount)
                .param("lineCount", lineCount)
                .param("firstEntryId", entryIds.getFirst())
                .param("lastEntryId", entryIds.getLast())
                .param("entryIds", entryIds.stream().map(UUID::toString).collect(Collectors.joining(",", "{", "}")))
                .param("entryDigests", entryDigests)
                .param("entriesSha256", entriesSha256)
                .param("chainSha256", chainSha256)
                .update();
    }

    /** Places the listed entries in the seal: one row each, which no other seal can ever take. */
    void insertMembers(UUID organizationId, long number, List<UUID> entryIds) {
        jdbc.sql("""
                        INSERT INTO ledger.sealed_entries (entry_id, organization_id, line_count, seal_number)
                        SELECT e.id, e.organization_id, e.line_count, :number
                        FROM ledger.entries e
                        WHERE e.organization_id = :organizationId AND e.id IN (:ids)""")
                .param("number", number)
                .param("organizationId", organizationId)
                .param("ids", entryIds)
                .update();
    }

    void insertTotals(UUID organizationId, long number, List<Total> totals) {
        for (Total total : totals) {
            jdbc.sql("""
                            INSERT INTO ledger.seal_totals (organization_id, seal_number, currency, debits, credits)
                            VALUES (:organizationId, :number, :currency, :debits, :credits)""")
                    .param("organizationId", organizationId)
                    .param("number", number)
                    .param("currency", total.currency())
                    .param("debits", total.debits())
                    .param("credits", total.credits())
                    .update();
        }
    }

    void advance(UUID organizationId, long number, byte[] chainSha256, Instant sealedAt) {
        jdbc.sql("""
                        UPDATE ledger.seal_chains SET last_number = :number, last_chain_sha256 = :sha256, last_sealed_at = :at
                        WHERE organization_id = :organizationId""")
                .param("number", number)
                .param("sha256", chainSha256)
                .param("at", timestamp(sealedAt))
                .param("organizationId", organizationId)
                .update();
    }

    Waiting waiting(UUID organizationId) {
        return jdbc.sql("""
                        SELECT count(*) AS entries, coalesce(sum(e.line_count), 0) AS lines, min(e.recorded_at) AS oldest
                        FROM ledger.entries e
                        WHERE e.organization_id = :organizationId
                            AND NOT EXISTS (SELECT 1 FROM ledger.sealed_entries s WHERE s.entry_id = e.id)""")
                .param("organizationId", organizationId)
                .query((rs, row) -> new Waiting(rs.getLong("entries"), rs.getLong("lines"), instant(rs, "oldest")))
                .single();
    }

    Waiting waitingBefore(UUID organizationId, Instant before) {
        return jdbc.sql("""
                        SELECT count(*) AS entries, coalesce(sum(e.line_count), 0) AS lines, min(e.recorded_at) AS oldest
                        FROM ledger.entries e
                        WHERE e.organization_id = :organizationId AND e.recorded_at < :before
                            AND NOT EXISTS (SELECT 1 FROM ledger.sealed_entries s WHERE s.entry_id = e.id)""")
                .param("organizationId", organizationId)
                .param("before", java.time.OffsetDateTime.ofInstant(before, java.time.ZoneOffset.UTC))
                .query((rs, row) -> new Waiting(rs.getLong("entries"), rs.getLong("lines"), instant(rs, "oldest")))
                .single();
    }

    Waiting waitingEverywhere() {
        return jdbc.sql("""
                        SELECT count(*) AS entries, coalesce(sum(e.line_count), 0) AS lines, min(e.recorded_at) AS oldest
                        FROM ledger.entries e
                        WHERE NOT EXISTS (SELECT 1 FROM ledger.sealed_entries s WHERE s.entry_id = e.id)""")
                .query((rs, row) -> new Waiting(rs.getLong("entries"), rs.getLong("lines"), instant(rs, "oldest")))
                .single();
    }

    List<UUID> organizationsWaiting() {
        return jdbc.sql("""
                        SELECT DISTINCT e.organization_id FROM ledger.entries e
                        WHERE NOT EXISTS (SELECT 1 FROM ledger.sealed_entries s WHERE s.entry_id = e.id)
                        ORDER BY e.organization_id""").query(UUID.class).list();
    }

    /** Every organization with a chain or an entry. */
    List<UUID> organizations() {
        return jdbc.sql("""
                        SELECT organization_id FROM ledger.seal_chains
                        UNION SELECT organization_id FROM ledger.entries
                        ORDER BY 1""").query(UUID.class).list();
    }

    /** The organization's seals, by number; newest first when {@code newestFirst}, below {@code before} when given. */
    List<StoredSeal> seals(UUID organizationId, Long before, int limit, boolean newestFirst) {
        return jdbc.sql("SELECT " + SEAL_COLUMNS + " FROM ledger.seals s WHERE s.organization_id = :organizationId"
                        + (before == null ? "" : " AND s.number < :before")
                        + (newestFirst ? " ORDER BY s.number DESC" : " ORDER BY s.number") + " LIMIT :limit")
                .param("organizationId", organizationId)
                .param("before", before, Types.BIGINT)
                .param("limit", limit)
                .query((rs, row) -> seal(rs))
                .list();
    }

    Optional<StoredSeal> seal(UUID organizationId, long number) {
        return jdbc.sql("SELECT " + SEAL_COLUMNS + " FROM ledger.seals s WHERE s.organization_id = :organizationId"
                        + " AND s.number = :number")
                .param("organizationId", organizationId)
                .param("number", number)
                .query((rs, row) -> seal(rs))
                .optional();
    }

    /** The totals of these seals of the organization, by seal number, each sorted by currency. */
    Map<Long, List<Total>> totals(UUID organizationId, Collection<Long> numbers) {
        Map<Long, List<Total>> totals = new LinkedHashMap<>();
        if (numbers.isEmpty()) {
            return totals;
        }
        jdbc.sql("""
                        SELECT seal_number, currency, debits, credits FROM ledger.seal_totals
                        WHERE organization_id = :organizationId AND seal_number IN (:numbers)
                        ORDER BY seal_number, currency""")
                .param("organizationId", organizationId)
                .param("numbers", List.copyOf(numbers))
                .query((rs, row) -> {
                    totals.computeIfAbsent(rs.getLong("seal_number"), number -> new ArrayList<>())
                            .add(new Total(rs.getString("currency"), rs.getLong("debits"), rs.getLong("credits")));
                    return null;
                })
                .list();
        return totals;
    }

    /** The entries the database places in this seal (its rows in ledger.sealed_entries), by identifier. */
    List<UUID> members(UUID organizationId, long number) {
        return jdbc.sql("""
                        SELECT entry_id FROM ledger.sealed_entries
                        WHERE organization_id = :organizationId AND seal_number = :number ORDER BY entry_id""")
                .param("organizationId", organizationId)
                .param("number", number)
                .query(UUID.class)
                .list();
    }

    private static SealedEntry entry(ResultSet rs, List<SealedLine> lines) throws SQLException {
        return new SealedEntry(
                rs.getObject("id", UUID.class),
                rs.getObject("organization_id", UUID.class),
                rs.getString("kind"),
                rs.getString("description"),
                rs.getInt("line_count"),
                instant(rs, "recorded_at"),
                rs.getObject("recorded_by", UUID.class),
                rs.getString("origin_type"),
                rs.getObject("origin_id", UUID.class),
                rs.getObject("reverses_entry_id", UUID.class),
                lines);
    }

    private static StoredSeal seal(ResultSet rs) throws SQLException {
        long previous = rs.getLong("previous_number");
        Long previousNumber = rs.wasNull() ? null : previous;
        String ids = rs.getString("entry_ids");
        List<UUID> entryIds = ids == null || ids.isEmpty()
                ? List.of()
                : java.util.Arrays.stream(ids.split(",")).map(UUID::fromString).toList();
        return new StoredSeal(
                rs.getObject("organization_id", UUID.class),
                rs.getLong("number"),
                previousNumber,
                rs.getBytes("previous_sha256"),
                rs.getInt("format_version"),
                instant(rs, "sealed_at"),
                rs.getObject("sealed_by", UUID.class),
                rs.getInt("entry_count"),
                rs.getInt("line_count"),
                rs.getObject("first_entry_id", UUID.class),
                rs.getObject("last_entry_id", UUID.class),
                entryIds,
                rs.getBytes("entry_digests"),
                rs.getBytes("entries_sha256"),
                rs.getBytes("chain_sha256"));
    }

    private static OffsetDateTime timestamp(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }
}
