package com.iamcesarcuellar.ledger.ledger.jobs;

import com.iamcesarcuellar.ledger.ledger.Seals;
import com.iamcesarcuellar.ledger.common.jobs.JobRuns;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The worker's sealing job (ADR 106). The API never switches it on ({@code ledger.seals.sealing.enabled}). */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "ledger.seals.sealing.enabled", havingValue = "true")
public class SealingConfiguration {

    @Bean
    SealingJob sealingJob(Seals seals, JobRuns runs, MeterRegistry meters, Clock clock) {
        return new SealingJob(seals, runs, meters, clock);
    }
}
