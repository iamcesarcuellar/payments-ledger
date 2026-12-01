package com.iamcesarcuellar.ledger.ledger.jobs;

import com.iamcesarcuellar.ledger.ledger.internal.LedgerEvents;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * The expiry of holds, a background job of the ledger. Only the worker switches it on
 * ({@code ledger.holds.expiry.enabled}); the API never expires holds, it only refuses to capture one whose
 * expiry has come.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "ledger.holds.expiry.enabled", havingValue = "true")
public class HoldExpiryConfiguration {

    @Bean
    HoldExpiryRepository holdExpiryRepository(JdbcClient jdbc) {
        return new HoldExpiryRepository(jdbc);
    }

    @Bean
    HoldExpirer holdExpirer(
            HoldExpiryRepository repository,
            LedgerEvents events,
            PlatformTransactionManager transactionManager,
            ObservationRegistry observations,
            MeterRegistry meters,
            Clock clock,
            @Value("${ledger.holds.expiry.batch-size:500}") int batchSize) {
        return new HoldExpirer(repository, events, transactionManager, observations, meters, clock, batchSize);
    }
}
