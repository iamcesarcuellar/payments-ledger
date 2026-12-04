package com.iamcesarcuellar.ledger.common.database;

import java.sql.SQLException;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;
import org.springframework.dao.DataAccessException;

/**
 * Which rule of the database refused a statement (ADR 206). Code that turns a refusal into an answer names the
 * constraint, or the unique index, it expects, and asks whether that one refused: a refusal by any other is not the case
 * it handles, and goes on as an unexpected error, which the API answers as an internal error and logs without the
 * database's detail (ADR 179), and which its metrics count as an error of the server.
 */
public final class DatabaseRefusals {

    private DatabaseRefusals() {}

    /** Whether the constraint or the unique index named refused the statement. */
    public static boolean by(DataAccessException failure, String constraint) {
        return constraint.equals(constraint(failure));
    }

    /** The name of the constraint or the unique index that refused the statement, when PostgreSQL names one. */
    public static String constraint(DataAccessException failure) {
        ServerErrorMessage refusal = refusal(failure);
        return refusal == null ? null : refusal.getConstraint();
    }

    /**
     * The detail of the refusal, read from the error's own fields: only for a trigger of the product that puts there the
     * identifier of what it refused. It is never logged nor answered.
     */
    public static String detail(DataAccessException failure) {
        ServerErrorMessage refusal = refusal(failure);
        return refusal == null ? null : refusal.getDetail();
    }

    /** PostgreSQL's report, found along the causes and, for a batch, its next exceptions. */
    private static ServerErrorMessage refusal(DataAccessException failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof PSQLException postgres && postgres.getServerErrorMessage() != null) {
                return postgres.getServerErrorMessage();
            }
            if (cause instanceof SQLException batch
                    && batch.getNextException() instanceof PSQLException next
                    && next.getServerErrorMessage() != null) {
                return next.getServerErrorMessage();
            }
        }
        return null;
    }
}
