package com.iamcesarcuellar.ledger.webhooks.jobs;

import com.iamcesarcuellar.ledger.common.jobs.MonitoredJob;
import com.iamcesarcuellar.ledger.common.jobs.MonitoredJob.Pending;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The webhooks' background job as the system's health shows it (ADR 116): sending the deliveries whose attempt is due.
 * What it has pending is the deliveries due now; those waiting for a later retry, the deliveries that failed for good and
 * the destinations disabled are told beside it. Counts of the whole system, never a destination's address.
 */
@Configuration(proxyBeanMethods = false)
public class WebhookJobsHealth {

    static final String NAME = "webhook-delivery";

    @Bean
    MonitoredJob webhookDeliveryHealth(
            JdbcClient jdbc, @Value("${ledger.webhooks.jobs.enabled:false}") boolean enabled) {
        return MonitoredJob.of(
                NAME,
                enabled,
                List.of(),
                now -> jdbc.sql("""
                        SELECT count(*) FILTER (WHERE status = 'pending' AND next_attempt_at <= :now) AS due,
                               min(next_attempt_at) FILTER (WHERE status = 'pending' AND next_attempt_at <= :now) AS due_at,
                               count(*) FILTER (WHERE status = 'pending' AND next_attempt_at > :now) AS waiting,
                               count(*) FILTER (WHERE status = 'failed') AS failed,
                               (SELECT count(*) FROM webhooks.endpoints WHERE status = 'disabled') AS disabled
                        FROM webhooks.deliveries WHERE status IN ('pending', 'failed')""")
                        .param("now", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                        .query((rs, row) -> {
                            OffsetDateTime oldest = rs.getObject("due_at", OffsetDateTime.class);
                            return new Pending(
                                    rs.getLong("due"),
                                    oldest == null ? null : oldest.toInstant(),
                                    Map.of(
                                            "waitingForRetry",
                                            rs.getLong("waiting"),
                                            "failed",
                                            rs.getLong("failed"),
                                            "destinationsDisabled",
                                            rs.getLong("disabled")));
                        })
                        .single());
    }
}
