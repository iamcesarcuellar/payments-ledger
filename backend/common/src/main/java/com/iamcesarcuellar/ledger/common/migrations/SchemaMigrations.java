package com.iamcesarcuellar.ledger.common.migrations;

import com.iamcesarcuellar.ledger.common.secrets.SecretBox;
import com.iamcesarcuellar.ledger.common.telemetry.DatabaseErrorDetail;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.function.Function;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.configuration.FluentConfiguration;
import org.flywaydb.core.api.migration.JavaMigration;
import org.postgresql.PGConnection;
import org.springframework.boot.logging.LogLevel;
import org.springframework.boot.logging.LoggingInitializationContext;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.datasource.AbstractDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

/**
 * What a migration job does (ADR 176), shared by the ledger's and the simulator's. The job logs in as the database's
 * administrator, runs one set of migrations with its own history as {@value #OWNER}, the role that owns every schema of
 * the product, sets the passwords of the services' roles from its configuration, and seals again the secrets that were
 * sealed with a key other than the active one (ADR 173). No service holds the administrator's password or the owner's
 * rights.
 */
public final class SchemaMigrations {

    /** The role that owns every schema of the product: it cannot log in, and only the migration jobs become it. */
    public static final String OWNER = "ledger_owner";

    /**
     * Run on each connection Flyway opens once the owner is prepared in the database, and on the job's own after its
     * migrations: the session becomes the owner, so that everything a migration creates belongs to it and no migration
     * runs with the administrator's rights. Flyway gives each migration back the role its connection opened with, the
     * owner's.
     */
    static final String AS_OWNER = "SET ROLE " + OWNER;

    /**
     * Whether the owner exists and may create schemas in this database: what the migration that creates it leaves in
     * each database it runs in. Roles belong to the whole server, so the role alone says nothing of this database.
     */
    private static final String OWNER_PREPARED = "SELECT CASE WHEN EXISTS (SELECT 1 FROM pg_roles WHERE rolname = '"
            + OWNER + "') THEN has_database_privilege('" + OWNER + "', current_database(), 'CREATE') ELSE false END";

    /**
     * Each set's history passes to the owner, who writes it from then on, while no migration runs: Flyway holds the
     * history locked while each migration runs, so a migration that gave it away would wait for itself for ever. On a
     * database whose history the owner made, or that has none yet, these change nothing.
     */
    private static final String LEDGER_HISTORY_TO_OWNER =
            "ALTER TABLE IF EXISTS public.flyway_schema_history OWNER TO " + OWNER;

    private static final String RAIL_HISTORY_TO_OWNER =
            "ALTER TABLE IF EXISTS rail.flyway_schema_history OWNER TO " + OWNER;

    /** The attributes of a role that the database lets a superuser alone say, whether to give them or to deny them. */
    private static final List<String> SUPERUSERS_ONLY = List.of("NOSUPERUSER", "NOREPLICATION", "NOBYPASSRLS");

    /** The product's roles that hold what {@link #SUPERUSERS_ONLY} denies. */
    private static final String ROLES_WITH_MORE = "SELECT rolname FROM pg_roles WHERE rolname IN ('" + OWNER
            + "', 'ledger_api', 'ledger_worker', 'rail_simulator') AND (rolsuper OR rolreplication OR rolbypassrls)"
            + " ORDER BY rolname";

    /**
     * The migration of a set that prepares the owner.
     *
     * @param version  its version
     * @param previous the version of the migration before it
     * @param resource its file on the class path
     */
    public record OwnerMigration(String version, String previous, String resource) {

        /** Its own text, without those attributes of the roles. */
        Resource without(List<String> attributes) {
            try {
                String text = new ClassPathResource(resource).getContentAsString(StandardCharsets.UTF_8);
                for (String attribute : attributes) {
                    text = text.replace(" " + attribute, "");
                }
                return new ByteArrayResource(text.getBytes(StandardCharsets.UTF_8), resource);
            } catch (IOException unreadable) {
                throw new UncheckedIOException(unreadable);
            }
        }
    }

    /** How a job logs in: as the administrator of the database. */
    public record Admin(String url, String user, String password) {

        @Override
        public String toString() {
            return "Admin[url=" + url + ", user=" + user + "]";
        }
    }

    /** One set of migrations, and the schema of its history: the ledger's, in public, or the simulator's, in rail. */
    public record History(String location, String schema) {

        public History {
            if (!"public".equals(schema) && !"rail".equals(schema)) {
                throw new IllegalArgumentException("A set of migrations keeps its history in public or in rail");
            }
        }
    }

    /** The ledger's migrations, with their history in public where the first one put it (ADR 32). */
    public static final History LEDGER = new History("classpath:db/migration", "public");

    /** The simulator's migrations, with their history in its own schema (ADR 43). */
    public static final History RAIL = new History("classpath:db/rail", "rail");

    private SchemaMigrations() {}

    /**
     * Runs the pending migrations of one set; returns how many ran. Flyway gives each migration back the role its
     * connection started with, so a set whose migration {@code ownerFrom} prepares the owner runs in two passes while
     * the owner is not prepared in the database: up to that migration as the administrator, and the rest as the owner.
     * A set without such a migration needs the owner prepared.
     */
    public static int migrate(Admin admin, History history, OwnerMigration ownerFrom, JavaMigration... javaMigrations)
            throws SQLException {
        int ran = 0;
        if (!ownerPrepared(admin)) {
            if (ownerFrom == null) {
                throw new IllegalStateException("The role " + OWNER + " is not prepared in this database: the ledger's"
                        + " migrations, which prepare it, run before the simulator's");
            }
            ran += superuser(admin)
                    ? migrateTo(ownerFrom.version(), admin, history, javaMigrations)
                    : migrateWithoutSuperuser(ownerFrom, admin, history, javaMigrations);
        }
        historyToOwner(admin, history);
        return ran + configure(admin, history, true, javaMigrations).load().migrate().migrationsExecuted;
    }

    private static int migrateTo(String version, Admin admin, History history, JavaMigration... javaMigrations) {
        return configure(admin, history, false, javaMigrations)
                .target(version)
                .load()
                .migrate()
                .migrationsExecuted;
    }

    /**
     * The first pass of an administrator that is not a superuser, as a managed database gives (ADR 239). The migration
     * that prepares the owner says every attribute of every role, and the database lets a superuser alone say three of
     * them ({@link #SUPERUSERS_ONLY}), even to say that a role has none: so its own text runs without those three, which
     * the roles are then checked not to have. Flyway records it first, with its version and its checksum as anywhere
     * else and without running it: if the job stops in between, the owner is not prepared and the next job comes back
     * here.
     */
    private static int migrateWithoutSuperuser(
            OwnerMigration migration, Admin admin, History history, JavaMigration... javaMigrations)
            throws SQLException {
        int ran = migrateTo(migration.previous(), admin, history, javaMigrations);
        configure(admin, history, false, javaMigrations)
                .target(migration.version())
                .skipExecutingMigrations(true)
                .load()
                .migrate();
        try (Connection connection = connect(admin);
                Statement statement = connection.createStatement()) {
            connection.setAutoCommit(false);
            // The administrator becomes and gives what belongs to the roles it creates, as a superuser may on its own.
            statement.execute("SET LOCAL createrole_self_grant = 'set, inherit'");
            ScriptUtils.executeSqlScript(
                    connection,
                    new EncodedResource(migration.without(SUPERUSERS_ONLY), StandardCharsets.UTF_8),
                    false,
                    false,
                    ScriptUtils.DEFAULT_COMMENT_PREFIX,
                    ScriptUtils.EOF_STATEMENT_SEPARATOR,
                    ScriptUtils.DEFAULT_BLOCK_COMMENT_START_DELIMITER,
                    ScriptUtils.DEFAULT_BLOCK_COMMENT_END_DELIMITER);
            statement.execute("GRANT CREATE ON SCHEMA public TO " + OWNER);
            statement.execute(LEDGER_HISTORY_TO_OWNER);
            statement.execute("REVOKE CREATE ON SCHEMA public FROM " + OWNER);
            try (ResultSet role = statement.executeQuery(ROLES_WITH_MORE)) {
                if (role.next()) {
                    throw new IllegalStateException("The database role " + role.getString(1) + " was already there with"
                            + " rights that only a superuser may take away: take them away, or drop it");
                }
            }
            connection.commit();
        }
        return ran + 1;
    }

    private static void historyToOwner(Admin admin, History history) throws SQLException {
        try (Connection connection = connect(admin);
                Statement alter = connection.createStatement()) {
            if ("public".equals(history.schema())) {
                alter.execute(LEDGER_HISTORY_TO_OWNER);
            } else {
                alter.execute(RAIL_HISTORY_TO_OWNER);
            }
        }
    }

    private static FluentConfiguration configure(
            Admin admin, History history, boolean asOwner, JavaMigration... javaMigrations) {
        FluentConfiguration configuration = Flyway.configure()
                .dataSource(connections(admin, asOwner))
                .locations(history.location())
                .javaMigrations(javaMigrations)
                .cleanDisabled(true);
        if ("public".equals(history.schema())) {
            configuration.defaultSchema("public");
        } else {
            configuration
                    .schemas(history.schema())
                    .defaultSchema(history.schema())
                    .createSchemas(true);
        }
        return configuration;
    }

    /**
     * Where Flyway takes its connections: the administrator's, each of which becomes the owner as it opens when
     * {@code asOwner}. Every connection, the one that keeps the history among them, so nothing of a migration is
     * written with the administrator's rights; and every one opened as the job opens all of its own.
     */
    private static DataSource connections(Admin admin, boolean asOwner) {
        return new AbstractDataSource() {
            @Override
            public Connection getConnection() throws SQLException {
                Connection connection = connect(admin);
                return asOwner ? becomeOwner(connection) : connection;
            }

            @Override
            public Connection getConnection(String user, String password) {
                throw new UnsupportedOperationException("The migration job connects as its administrator only");
            }
        };
    }

    private static boolean ownerPrepared(Admin admin) throws SQLException {
        try (Connection connection = connect(admin);
                Statement statement = connection.createStatement();
                ResultSet row = statement.executeQuery(OWNER_PREPARED)) {
            row.next();
            return row.getBoolean(1);
        }
    }

    private static boolean superuser(Admin admin) throws SQLException {
        try (Connection connection = connect(admin);
                Statement statement = connection.createStatement();
                ResultSet row = statement.executeQuery("SELECT rolsuper FROM pg_roles WHERE rolname = current_user")) {
            row.next();
            return row.getBoolean(1);
        }
    }

    /**
     * The job's lines in the services' format (ECS JSON on the console, at INFO), without starting an application: the
     * migrations' own lines say what ran, and nothing the job logs carries a secret.
     */
    public static void logAs(String name) {
        StandardEnvironment environment = new StandardEnvironment();
        environment
                .getPropertySources()
                .addFirst(new MapPropertySource(
                        "migration-job",
                        Map.of(
                                "spring.application.name", name,
                                "logging.structured.format.console", "ecs",
                                "logging.level.root", "INFO")));
        LoggingSystem logging = LoggingSystem.get(SchemaMigrations.class.getClassLoader());
        logging.beforeInitialize();
        logging.initialize(new LoggingInitializationContext(environment), null, null);
        logging.setLogLevel(LoggingSystem.ROOT_LOGGER_NAME, LogLevel.INFO);
    }

    /** A setting of the job's environment that must be there. */
    public static String required(Map<String, String> environment, String name) {
        String value = environment.get(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("The migration job needs " + name);
        }
        return value.strip();
    }

    /**
     * Sets the password of each role, by name. The driver makes the SCRAM verifier and sends only that: the password
     * itself never reaches the server, nor its logs.
     */
    public static void setPasswords(Admin admin, Map<String, String> passwords) throws SQLException {
        for (Map.Entry<String, String> role : passwords.entrySet()) {
            if (role.getValue() == null || role.getValue().isBlank()) {
                throw new IllegalStateException("No password is configured for the database role " + role.getKey());
            }
        }
        try (Connection connection = connect(admin)) {
            PGConnection driver = connection.unwrap(PGConnection.class);
            for (Map.Entry<String, String> role : passwords.entrySet()) {
                driver.alterUserPassword(role.getKey(), role.getValue().toCharArray(), "scram-sha-256");
            }
        }
    }

    /** A connection of the administrator's that has become the owner, for the work of a job after its migrations. */
    public static Connection connectAsOwner(Admin admin) throws SQLException {
        return becomeOwner(connect(admin));
    }

    private static Connection becomeOwner(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(AS_OWNER);
        } catch (SQLException refused) {
            connection.close();
            throw refused;
        }
        return connection;
    }

    /**
     * The values of one sealed column that must be written again: those still as they were, sealed now, and those
     * sealed with another key, sealed again with the active one. Each value's place is given by {@code place}.
     */
    public static <K> Map<K, String> resealed(SecretBox box, Map<K, String> stored, Function<K, String> place) {
        Map<K, String> changed = new LinkedHashMap<>();
        stored.forEach((id, value) -> {
            if (value == null) {
                return;
            }
            if (!SecretBox.isSealed(value)) {
                changed.put(id, box.seal(value, place.apply(id)));
            } else if (!box.sealedWithActiveKey(value)) {
                changed.put(id, box.seal(box.open(value, place.apply(id)), place.apply(id)));
            }
        });
        return changed;
    }

    /**
     * The rows of a query of two columns, an identifier and a value, in their order. The caller prepares the statement
     * from its own text (ADR 168).
     */
    public static Map<Object, String> rows(PreparedStatement query) throws SQLException {
        Map<Object, String> rows = new LinkedHashMap<>();
        try (ResultSet row = query.executeQuery()) {
            while (row.next()) {
                rows.put(row.getObject(1), row.getString(2));
            }
        }
        return rows;
    }

    /**
     * Writes each changed value with a statement the caller prepared, of two parameters: the value, then the row's
     * identifier. Answers how many it wrote.
     */
    public static int write(PreparedStatement update, Map<Object, String> changed) throws SQLException {
        if (changed.isEmpty()) {
            return 0;
        }
        for (Map.Entry<Object, String> value : changed.entrySet()) {
            update.setString(1, value.getValue());
            update.setObject(2, value.getKey());
            update.addBatch();
        }
        update.executeBatch();
        return changed.size();
    }

    /**
     * Each connection of the job, its errors as the services' (ADR 179): without the values of the row the database
     * refused.
     */
    private static Connection connect(Admin admin) throws SQLException {
        Properties properties = new Properties();
        properties.setProperty("user", admin.user());
        properties.setProperty("password", admin.password());
        properties.setProperty(DatabaseErrorDetail.SETTING, "false");
        return DriverManager.getConnection(admin.url(), properties);
    }
}
