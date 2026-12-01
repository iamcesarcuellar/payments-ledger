package com.iamcesarcuellar.ledger.payments.jobs;

import com.iamcesarcuellar.ledger.common.jobs.MonitoredJob;
import com.iamcesarcuellar.ledger.common.jobs.MonitoredJob.Pending;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The payments' background job as the system's health shows it (ADR 116): settling with the rail the incoming payments,
 * returns and refunds its answers left open. What it has pending is read from the payments schema: accepted payments the
 * rail has not confirmed, and returns and refunds it has not answered.
 */
@Configuration(proxyBeanMethods = false)
public class PaymentJobsHealth {

    @Bean
    MonitoredJob paymentResolutionHealth(
            JdbcClient jdbc, @Value("${ledger.payments.jobs.enabled:false}") boolean enabled) {
        return MonitoredJob.of(
                "payment-resolution",
                enabled,
                List.of(
                        "ledger.payments.resolve.awaiting",
                        "ledger.payments.resolve.returns",
                        "ledger.payments.resolve.refunds"),
                now -> jdbc.sql("""
                        SELECT (SELECT count(*) FROM payments.incoming_payments WHERE status = 'accepted') AS payments,
                               (SELECT min(decided_at) FROM payments.incoming_payments WHERE status = 'accepted') AS payments_at,
                               (SELECT count(*) FROM payments.payment_returns WHERE status = 'pending') AS returns,
                               (SELECT min(requested_at) FROM payments.payment_returns WHERE status = 'pending') AS returns_at,
                               (SELECT count(*) FROM payments.payment_refunds WHERE status = 'pending') AS refunds,
                               (SELECT min(requested_at) FROM payments.payment_refunds WHERE status = 'pending') AS refunds_at""")
                        .query((rs, row) -> {
                            long payments = rs.getLong("payments");
                            long returns = rs.getLong("returns");
                            long refunds = rs.getLong("refunds");
                            Instant oldest = Stream.of(
                                            rs.getObject("payments_at", OffsetDateTime.class),
                                            rs.getObject("returns_at", OffsetDateTime.class),
                                            rs.getObject("refunds_at", OffsetDateTime.class))
                                    .filter(java.util.Objects::nonNull)
                                    .map(OffsetDateTime::toInstant)
                                    .min(Instant::compareTo)
                                    .orElse(null);
                            return new Pending(
                                    payments + returns + refunds,
                                    oldest,
                                    Map.of("payments", payments, "returns", returns, "refunds", refunds));
                        })
                        .single());
    }
}
