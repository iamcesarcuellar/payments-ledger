package com.iamcesarcuellar.ledger.pricing.internal;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/** Conversions between the clock's instants and PostgreSQL's timestamptz, and the nil identifier of a series' key. */
final class PricingSql {

    /** Stands for "no wallet" in the key of a series: the organization's default, not a merchant's exception. */
    static final UUID DEFAULT_SERIES = new UUID(0L, 0L);

    private PricingSql() {
    }

    static OffsetDateTime timestamp(Instant instant) {
        return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
    }

    static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    static Integer integer(ResultSet rs, String column) throws SQLException {
        int value = rs.getInt(column);
        return rs.wasNull() ? null : value;
    }

    static Long longValue(ResultSet rs, String column) throws SQLException {
        long value = rs.getLong(column);
        return rs.wasNull() ? null : value;
    }

    static UUID series(UUID walletId) {
        return walletId == null ? DEFAULT_SERIES : walletId;
    }
}
