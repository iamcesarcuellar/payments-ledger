package com.iamcesarcuellar.ledger.common.idempotency;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.json.JsonMapper;

/**
 * The idempotency store and its users, in every service that has a database. The rail simulator has
 * none, and gets none of this. Only the worker purges expired keys
 * ({@code ledger.idempotency.purge.enabled}).
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnClass(name = "org.springframework.jdbc.core.simple.JdbcClient")
public class IdempotencyConfiguration {

    @Bean
    IdempotencyStore idempotencyStore(JdbcClient jdbc) {
        return new IdempotencyStore(jdbc);
    }

    @Bean
    Idempotency idempotency(IdempotencyStore store, PlatformTransactionManager transactionManager, JsonMapper mapper,
            MeterRegistry meters, Clock clock, @Value("${ledger.idempotency.key-lifetime:24h}") Duration keyLifetime) {
        return new Idempotency(store, transactionManager, mapper, meters, clock, keyLifetime);
    }

    @Bean
    @ConditionalOnProperty(name = "ledger.idempotency.purge.enabled", havingValue = "true")
    IdempotencyKeyPurge idempotencyKeyPurge(IdempotencyStore store, ObservationRegistry observations, MeterRegistry meters,
            Clock clock) {
        return new IdempotencyKeyPurge(store, observations, meters, clock);
    }
}
