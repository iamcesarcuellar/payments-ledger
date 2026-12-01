package com.iamcesarcuellar.ledger.ledger.jobs;

import com.iamcesarcuellar.ledger.common.jobs.MonitoredJob;
import com.iamcesarcuellar.ledger.common.jobs.MonitoredJob.Pending;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The ledger's background jobs as the system's health shows them (ADR 116): folding the balances' deltas, expiring holds,
 * and sealing. What each has pending is read from the ledger's schema, as counts and instants of the whole system.
 */
@Configuration(proxyBeanMethods = false)
public class LedgerJobsHealth {

    public static final String SEALING = "sealing";

    @Bean
    MonitoredJob balanceFoldingHealth(
            JdbcClient jdbc, @Value("${ledger.balances.folding.enabled:false}") boolean enabled) {
        return MonitoredJob.of(
                "balance-folding",
                enabled,
                List.of("ledger.balances.fold"),
                now -> jdbc.sql("""
                        SELECT count(*) AS pending, min(created_at) AS oldest FROM ledger.balance_deltas""")
                        .query((rs, row) -> Pending.of(
                                rs.getLong("pending"), instant(rs.getObject("oldest", OffsetDateTime.class))))
                        .single());
    }

    @Bean
    MonitoredJob holdExpiryHealth(JdbcClient jdbc, @Value("${ledger.holds.expiry.enabled:false}") boolean enabled) {
        return MonitoredJob.of(
                "hold-expiry",
                enabled,
                List.of("ledger.holds.expire"),
                now -> jdbc.sql("""
                        SELECT count(*) AS pending, min(expires_at) AS oldest FROM ledger.holds
                        WHERE status = 'active' AND expires_at <= :now""")
                        .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                        .query((rs, row) -> Pending.of(
                                rs.getLong("pending"), instant(rs.getObject("oldest", OffsetDateTime.class))))
                        .single());
    }

    @Bean
    MonitoredJob sealingHealth(JdbcClient jdbc, @Value("${ledger.seals.sealing.enabled:false}") boolean enabled) {
        return MonitoredJob.of(
                SEALING,
                enabled,
                List.of(),
                now -> jdbc.sql("""
                        SELECT count(*) AS pending, min(e.recorded_at) AS oldest FROM ledger.entries e
                        WHERE NOT EXISTS (SELECT 1 FROM ledger.sealed_entries s WHERE s.entry_id = e.id)""")
                        .query((rs, row) -> Pending.of(
                                rs.getLong("pending"), instant(rs.getObject("oldest", OffsetDateTime.class))))
                        .single());
    }

    private static Instant instant(OffsetDateTime value) {
        return value == null ? null : value.toInstant();
    }
}
