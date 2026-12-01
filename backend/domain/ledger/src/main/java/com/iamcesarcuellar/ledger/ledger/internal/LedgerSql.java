package com.iamcesarcuellar.ledger.ledger.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;
import org.springframework.dao.DataAccessException;

/** Conversions between the clock's instants and PostgreSQL's timestamptz, and the reading of refused constraints. */
final class LedgerSql {

    private LedgerSql() {}

    static OffsetDateTime timestamp(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    /** The name of the constraint that refused a statement, when PostgreSQL reports one. */
    static String refusedConstraint(DataAccessException failure) {
        ServerErrorMessage refusal = refusal(failure);
        return refusal == null ? null : refusal.getConstraint();
    }

    /** The detail of the refusal; a trigger of the ledger puts there the identifier of what it refused. */
    static String refusedDetail(DataAccessException failure) {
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
