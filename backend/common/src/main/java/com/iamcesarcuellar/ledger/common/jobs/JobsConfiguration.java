package com.iamcesarcuellar.ledger.common.jobs;

import java.time.Clock;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.json.JsonMapper;

/**
 * The record of the background jobs (ADR 116): what each job tells of its runs, and where the worker keeps its
 * measurements for the API. Only the worker measures ({@code ledger.health.jobs.monitor.enabled}).
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnClass(name = "org.springframework.jdbc.core.simple.JdbcClient")
public class JobsConfiguration {

    @Bean
    JobRuns jobRuns(Clock clock) {
        return new JobRuns(clock);
    }

    @Bean
    JobStatusStore jobStatusStore(JdbcClient jdbc, JsonMapper json) {
        return new JobStatusStore(jdbc, json);
    }

    @Bean
    JobRunObservations jobRunObservations(
            org.springframework.beans.factory.ObjectProvider<MonitoredJob> jobs, JobRuns runs) {
        return new JobRunObservations(jobs, runs);
    }

    @Bean
    @ConditionalOnProperty(name = "ledger.health.jobs.monitor.enabled", havingValue = "true")
    JobStatusMonitor jobStatusMonitor(
            List<MonitoredJob> jobs,
            JobRuns runs,
            JobStatusStore store,
            PlatformTransactionManager transactions,
            Clock clock) {
        return new JobStatusMonitor(jobs, runs, store, transactions, clock);
    }
}
