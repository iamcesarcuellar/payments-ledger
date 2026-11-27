package com.iamcesarcuellar.ledger.reconciliation.jobs;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/**
 * The background jobs of reconciliation (ADR 45, 90): reading every enrolled organization's mailbox of settlement files
 * every so often, and reconciling what is ready (files whose cut the ledger's copy has reached, and what arrived after
 * the last cut), then measuring what waits. Only the worker switches them on ({@code ledger.reconciliation.jobs.enabled});
 * the API reads a mailbox only when a member asks.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "ledger.reconciliation.jobs.enabled", havingValue = "true")
@Import(ReconciliationJob.class)
public class ReconciliationJobsConfiguration {
}
