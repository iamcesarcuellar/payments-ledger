package com.iamcesarcuellar.ledger.ledger.jobs;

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
 * The ledger's background jobs. This package holds what the worker runs and nothing it does not need:
 * the worker scans only it, the API never switches it on ({@code ledger.balances.folding.enabled}).
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "ledger.balances.folding.enabled", havingValue = "true")
public class BalanceFoldingConfiguration {

    @Bean
    FoldingRepository foldingRepository(JdbcClient jdbc) {
        return new FoldingRepository(jdbc);
    }

    @Bean
    BalanceFolder balanceFolder(
            FoldingRepository folding,
            PlatformTransactionManager transactionManager,
            ObservationRegistry observations,
            MeterRegistry meters,
            Clock clock,
            @Value("${ledger.balances.folding.batch-size:500}") int batchSize) {
        return new BalanceFolder(folding, transactionManager, observations, meters, clock, batchSize);
    }
}
