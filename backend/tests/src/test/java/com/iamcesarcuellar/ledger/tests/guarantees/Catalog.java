package com.iamcesarcuellar.ledger.tests.guarantees;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The inventory of the database's guarantees (ADR 128), read from the migrated test database's catalog and never
 * written by hand: in every schema of the product (all but PostgreSQL's own and public, where only Flyway's history lives),
 * each check constraint, each unique constraint, each foreign key of more than one column, each exclusion constraint,
 * each trigger, each unique index that no constraint owns (partial or on an expression); and, for the criterion by table,
 * each table with its required columns, its primary key and its foreign keys of one column.
 */
final class Catalog {

    static final String SCHEMAS = """
            SELECT n.oid FROM pg_namespace n
            WHERE n.nspname NOT IN ('pg_catalog', 'information_schema', 'pg_toast', 'public')
              AND n.nspname NOT LIKE 'pg_temp%' AND n.nspname NOT LIKE 'pg_toast_temp%'""";

    /** One guarantee: its kind, where it is, its name and what it says. */
    record Guarantee(String kind, String schema, String table, String name, String definition, String function) {

        String id() {
            return schema + "." + table + "." + name;
        }
    }

    /** A table, for the criterion by table: its required columns, its primary key and its foreign keys of one column. */
    record Table(
            String schema,
            String name,
            List<String> required,
            String primaryKey,
            List<String> primaryColumns,
            Map<String, String> simpleForeignKeys,
            List<String> generated) {

        String id() {
            return schema + "." + name;
        }
    }

    private Catalog() {}

    static List<Guarantee> guarantees(Connection connection) throws SQLException {
        List<Guarantee> found = new ArrayList<>();
        query(connection, """
                SELECT n.nspname, c.relname, k.conname, k.contype, pg_get_constraintdef(k.oid), cardinality(k.conkey)
                FROM pg_constraint k JOIN pg_class c ON c.oid = k.conrelid JOIN pg_namespace n ON n.oid = c.relnamespace
                WHERE n.oid IN (%s) AND c.relname <> 'flyway_schema_history'
                  AND (k.contype IN ('c', 'u', 'x') OR (k.contype = 'f' AND cardinality(k.conkey) > 1))
                ORDER BY 1, 2, 3""".formatted(SCHEMAS), row -> {
            String kind = switch (row.getString(4)) {
                case "c" -> "check";
                case "u" -> "unique";
                case "x" -> "exclusion";
                default -> "foreign-key";
            };
            found.add(
                    new Guarantee(kind, row.getString(1), row.getString(2), row.getString(3), row.getString(5), null));
        });
        query(
                connection,
                """
                SELECT n.nspname, t.relname, i.relname, pg_get_indexdef(x.indexrelid), x.indpred IS NOT NULL
                FROM pg_index x JOIN pg_class i ON i.oid = x.indexrelid JOIN pg_class t ON t.oid = x.indrelid
                JOIN pg_namespace n ON n.oid = t.relnamespace
                WHERE n.oid IN (%s) AND x.indisunique AND t.relname <> 'flyway_schema_history'
                  AND NOT EXISTS (SELECT 1 FROM pg_constraint k WHERE k.conindid = x.indexrelid AND k.contype IN ('p', 'u', 'x'))
                ORDER BY 1, 2, 3""".formatted(SCHEMAS),
                row -> found.add(new Guarantee(
                        row.getBoolean(5) ? "partial-unique-index" : "unique-index",
                        row.getString(1),
                        row.getString(2),
                        row.getString(3),
                        row.getString(4),
                        null)));
        query(
                connection,
                """
                SELECT n.nspname, c.relname, t.tgname, pg_get_triggerdef(t.oid), fn.nspname || '.' || f.proname
                FROM pg_trigger t JOIN pg_class c ON c.oid = t.tgrelid JOIN pg_namespace n ON n.oid = c.relnamespace
                JOIN pg_proc f ON f.oid = t.tgfoid JOIN pg_namespace fn ON fn.oid = f.pronamespace
                WHERE n.oid IN (%s) AND NOT t.tgisinternal AND c.relname <> 'flyway_schema_history'
                ORDER BY 1, 2, 3""".formatted(SCHEMAS),
                row -> found.add(new Guarantee(
                        "trigger",
                        row.getString(1),
                        row.getString(2),
                        row.getString(3),
                        row.getString(4),
                        row.getString(5))));
        return found;
    }

    static List<Table> tables(Connection connection) throws SQLException {
        Map<String, Table> tables = new LinkedHashMap<>();
        query(connection, """
                SELECT n.nspname, c.relname,
                       coalesce((SELECT array_agg(a.attname::text ORDER BY a.attnum) FROM pg_attribute a
                                 WHERE a.attrelid = c.oid AND a.attnum > 0 AND NOT a.attisdropped AND a.attnotnull
                                   AND a.attgenerated = '' AND a.attidentity = ''), '{}'),
                       (SELECT k.conname FROM pg_constraint k WHERE k.conrelid = c.oid AND k.contype = 'p'),
                       coalesce((SELECT array_agg(a.attname::text ORDER BY array_position(k.conkey, a.attnum))
                                 FROM pg_constraint k JOIN pg_attribute a ON a.attrelid = c.oid AND a.attnum = ANY (k.conkey)
                                 WHERE k.conrelid = c.oid AND k.contype = 'p'), '{}'),
                       coalesce((SELECT array_agg(a.attname::text ORDER BY a.attnum) FROM pg_attribute a
                                 WHERE a.attrelid = c.oid AND a.attnum > 0 AND NOT a.attisdropped
                                   AND (a.attgenerated <> '' OR a.attidentity <> '')), '{}')
                FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
                WHERE n.oid IN (%s) AND c.relkind IN ('r', 'p') AND c.relname <> 'flyway_schema_history'
                ORDER BY 1, 2""".formatted(SCHEMAS), row -> {
            Table table = new Table(
                    row.getString(1),
                    row.getString(2),
                    List.of((String[]) row.getArray(3).getArray()),
                    row.getString(4),
                    List.of((String[]) row.getArray(5).getArray()),
                    new LinkedHashMap<>(),
                    List.of((String[]) row.getArray(6).getArray()));
            tables.put(table.id(), table);
        });
        query(
                connection,
                """
                SELECT n.nspname, c.relname, k.conname, a.attname
                FROM pg_constraint k JOIN pg_class c ON c.oid = k.conrelid JOIN pg_namespace n ON n.oid = c.relnamespace
                JOIN pg_attribute a ON a.attrelid = c.oid AND a.attnum = k.conkey[1]
                WHERE n.oid IN (%s) AND k.contype = 'f' AND cardinality(k.conkey) = 1 AND c.relname <> 'flyway_schema_history'
                ORDER BY 1, 2, 3""".formatted(SCHEMAS),
                row -> tables.get(row.getString(1) + "." + row.getString(2))
                        .simpleForeignKeys()
                        .put(row.getString(3), row.getString(4)));
        return List.copyOf(tables.values());
    }

    private interface Row {
        void read(ResultSet row) throws SQLException;
    }

    private static void query(Connection connection, String sql, Row reader) throws SQLException {
        try (Statement statement = connection.createStatement();
                ResultSet rows = statement.executeQuery(sql)) {
            while (rows.next()) {
                reader.read(rows);
            }
        }
    }
}
