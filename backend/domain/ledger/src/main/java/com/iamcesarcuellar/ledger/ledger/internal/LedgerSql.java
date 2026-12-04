package com.iamcesarcuellar.ledger.ledger.internal;

import com.iamcesarcuellar.ledger.common.database.DatabaseRefusals;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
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

    /** The name of the constraint that refused a statement, when PostgreSQL reports one (ADR 206). */
    static String refusedConstraint(DataAccessException failure) {
        return DatabaseRefusals.constraint(failure);
    }

    /** The detail of the refusal; a trigger of the ledger puts there the identifier of what it refused. */
    static String refusedDetail(DataAccessException failure) {
        return DatabaseRefusals.detail(failure);
    }
}
