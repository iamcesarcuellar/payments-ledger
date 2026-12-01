package com.iamcesarcuellar.ledger.common.invariants.jobs;

import com.iamcesarcuellar.ledger.common.invariants.InvariantEvaluator;
import com.iamcesarcuellar.ledger.common.invariants.InvariantStore;
import com.iamcesarcuellar.ledger.common.jobs.JobRuns;
import com.iamcesarcuellar.ledger.common.jobs.MonitoredJob;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The worker's job that evaluates the invariants (ADR 115), switched on by {@code ledger.invariants.job.enabled}; the API
 * never runs it. What it has pending (the organizations whose activity waits for an evaluation) is part of the health.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnClass(name = "org.springframework.jdbc.core.simple.JdbcClient")
public class InvariantJobsConfiguration {

    @Bean
    @ConditionalOnProperty(name = "ledger.invariants.job.enabled", havingValue = "true")
    InvariantJob invariantJob(InvariantEvaluator evaluator, InvariantStore store, JobRuns runs, MeterRegistry meters) {
        return new InvariantJob(evaluator, store, runs, meters);
    }

    @Bean
    MonitoredJob invariantEvaluationJob(
            ObjectProvider<InvariantJob> job, @Value("${ledger.invariants.job.enabled:false}") boolean enabled) {
        return new MonitoredJob() {
            @Override
            public String name() {
                return InvariantJob.NAME;
            }

            @Override
            public boolean enabled() {
                return enabled;
            }

            @Override
            public Pending pending(Instant now) {
                InvariantJob running = job.getIfAvailable();
                if (running == null) {
                    return Pending.of(0, null);
                }
                Map<UUID, Instant> waiting = running.pending();
                Instant oldest =
                        waiting.values().stream().min(Instant::compareTo).orElse(null);
                return Pending.of(waiting.size(), oldest);
            }
        };
    }
}
