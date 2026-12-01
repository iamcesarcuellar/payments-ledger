package com.iamcesarcuellar.ledger.testing;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import javax.sql.DataSource;
import org.postgresql.PGConnection;
import org.springframework.jdbc.datasource.DelegatingDataSource;

/**
 * The tests' point of failure (ADR 127), which exists only in the tests' application: every connection the product takes
 * from its pool passes through here. A request that carries the header {@value #HEADER} with a number {@code n} has its
 * connection cut by the database at the {@code n}-th step of its work (each statement and each commit is a step): before
 * that step runs, the server is asked to end the session (pg_terminate_backend), so the step fails as a connection lost in
 * the middle of a transaction would, and the server rolls back what the transaction had done. It also counts, for the
 * concurrency tests, every SQL error by its state: a deadlock is 40P01 (ADR 126).
 */
public final class FaultPoint {

    /** The request header that arms the point for that request. */
    public static final String HEADER = "Test-Fault-Step";

    private static final ThreadLocal<int[]> ARMED = new ThreadLocal<>();
    private static final Map<String, AtomicLong> ERRORS = new ConcurrentHashMap<>();
    private static final AtomicLong CUTS = new AtomicLong();
    private static final Set<String> STEPS = Set.of(
            "execute", "executeQuery", "executeUpdate", "executeBatch", "executeLargeUpdate", "executeLargeBatch");

    private FaultPoint() {}

    /** Arms the point on this thread: its {@code step}-th step is cut. */
    public static void arm(int step) {
        ARMED.set(new int[] {step});
    }

    public static void disarm() {
        ARMED.remove();
    }

    /** How many connections the point has cut so far. */
    public static long cuts() {
        return CUTS.get();
    }

    /** How many SQL errors of that state the product met so far, in every thread. */
    public static long errors(String sqlState) {
        AtomicLong count = ERRORS.get(sqlState);
        return count == null ? 0 : count.get();
    }

    /** Wraps the product's data source. */
    static DataSource wrap(DataSource dataSource) {
        return new DelegatingDataSource(dataSource) {
            @Override
            public Connection getConnection() throws SQLException {
                return connection(super.getConnection());
            }

            @Override
            public Connection getConnection(String username, String password) throws SQLException {
                return connection(super.getConnection(username, password));
            }
        };
    }

    private static Connection connection(Connection raw) {
        return (Connection) Proxy.newProxyInstance(
                FaultPoint.class.getClassLoader(), new Class<?>[] {Connection.class}, new ConnectionHandler(raw));
    }

    private static final class ConnectionHandler implements InvocationHandler {

        private final Connection raw;

        ConnectionHandler(Connection raw) {
            this.raw = raw;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] arguments) throws Throwable {
            String name = method.getName();
            if (name.equals("commit")) {
                step(raw);
            }
            Object result = call(raw, method, arguments);
            if (result instanceof Statement statement
                    && (name.equals("prepareStatement")
                            || name.equals("createStatement")
                            || name.equals("prepareCall"))) {
                Class<?> type = statement instanceof CallableStatement
                        ? CallableStatement.class
                        : statement instanceof PreparedStatement ? PreparedStatement.class : Statement.class;
                return Proxy.newProxyInstance(
                        FaultPoint.class.getClassLoader(),
                        new Class<?>[] {type},
                        (statementProxy, statementMethod, statementArguments) -> {
                            if (STEPS.contains(statementMethod.getName())) {
                                step(raw);
                            }
                            return call(statement, statementMethod, statementArguments);
                        });
            }
            return result;
        }
    }

    private static Object call(Object target, Method method, Object[] arguments) throws Throwable {
        try {
            return method.invoke(target, arguments);
        } catch (InvocationTargetException failed) {
            Throwable cause = failed.getCause();
            if (cause instanceof SQLException sql && sql.getSQLState() != null) {
                ERRORS.computeIfAbsent(sql.getSQLState(), state -> new AtomicLong())
                        .incrementAndGet();
            }
            throw cause;
        }
    }

    /** One step of an armed thread's work: the armed one asks the server to end this connection's session first. */
    private static void step(Connection raw) throws SQLException {
        int[] remaining = ARMED.get();
        if (remaining == null) {
            return;
        }
        remaining[0]--;
        if (remaining[0] != 0) {
            return;
        }
        ARMED.remove();
        int backend = raw.unwrap(PGConnection.class).getBackendPID();
        try (Connection admin = TestDatabase.connect();
                Statement statement = admin.createStatement()) {
            statement.execute("SELECT pg_terminate_backend(" + backend + ", 5000)");
        }
        CUTS.incrementAndGet();
    }
}
