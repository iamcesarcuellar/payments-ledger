package com.iamcesarcuellar.ledger.payouts.jobs;

import com.iamcesarcuellar.ledger.common.jobs.MonitoredJob;
import com.iamcesarcuellar.ledger.common.jobs.MonitoredJob.Pending;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The payouts' background job as the system's health shows it (ADR 116): sending the batches' files to the bank and taking
 * its answers. What it has pending is the batches closed and not sent yet, the ledger's own work; the batches sent and not
 * answered, which wait for the bank's business day by design, and the payouts waiting for the next cutoff are told beside
 * it, not counted in its age.
 */
@Configuration(proxyBeanMethods = false)
public class PayoutJobsHealth {

    @Bean
    MonitoredJob payoutBatchesHealth(JdbcClient jdbc, @Value("${ledger.payouts.jobs.enabled:false}") boolean enabled) {
        return MonitoredJob.of(
                "payout-batches",
                enabled,
                List.of("ledger.payouts.bank.exchange"),
                now -> jdbc.sql("""
                        SELECT (SELECT count(*) FROM payouts.batches WHERE sent_at IS NULL) AS unsent,
                               (SELECT min(closed_at) FROM payouts.batches WHERE sent_at IS NULL) AS unsent_at,
                               (SELECT count(*) FROM payouts.batches WHERE sent_at IS NOT NULL AND answered_at IS NULL)
                                   AS unanswered,
                               (SELECT count(*) FROM payouts.payouts WHERE status = 'requested') AS waiting_cutoff""")
                        .query((rs, row) -> {
                            OffsetDateTime oldest = rs.getObject("unsent_at", OffsetDateTime.class);
                            return new Pending(
                                    rs.getLong("unsent"),
                                    oldest == null ? null : oldest.toInstant(),
                                    Map.of(
                                            "unanswered",
                                            rs.getLong("unanswered"),
                                            "waitingForCutoff",
                                            rs.getLong("waiting_cutoff")));
                        })
                        .single());
    }
}
