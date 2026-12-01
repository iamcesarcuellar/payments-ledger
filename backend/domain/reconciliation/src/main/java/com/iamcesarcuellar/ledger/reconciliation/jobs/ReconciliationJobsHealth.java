package com.iamcesarcuellar.ledger.reconciliation.jobs;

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
 * The reconciliation's background job as the system's health shows it (ADR 116): reading the rail's mailbox of settlement
 * files and reconciling them. What it has pending is the files kept and not reconciled yet; the files waiting for the one
 * before them are told beside it.
 */
@Configuration(proxyBeanMethods = false)
public class ReconciliationJobsHealth {

    @Bean
    MonitoredJob reconciliationMailboxHealth(
            JdbcClient jdbc, @Value("${ledger.reconciliation.jobs.enabled:false}") boolean enabled) {
        return MonitoredJob.of(
                "reconciliation-mailbox",
                enabled,
                List.of("ledger.reconciliation.mailboxes"),
                now -> jdbc.sql("""
                        SELECT (SELECT count(*) FROM reconciliation.files WHERE status = 'validated') AS validated,
                               (SELECT min(received_at) FROM reconciliation.files WHERE status = 'validated') AS validated_at,
                               (SELECT count(*) FROM reconciliation.files WHERE status = 'waiting_previous') AS waiting,
                               (SELECT count(*) FROM reconciliation.participants) AS participants""")
                        .query((rs, row) -> {
                            OffsetDateTime oldest = rs.getObject("validated_at", OffsetDateTime.class);
                            return new Pending(
                                    rs.getLong("validated"),
                                    oldest == null ? null : oldest.toInstant(),
                                    Map.of(
                                            "waitingForPrevious",
                                            rs.getLong("waiting"),
                                            "participants",
                                            rs.getLong("participants")));
                        })
                        .single());
    }
}
