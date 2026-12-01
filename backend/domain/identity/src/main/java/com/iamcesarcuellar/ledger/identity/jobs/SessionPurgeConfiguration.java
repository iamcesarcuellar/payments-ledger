package com.iamcesarcuellar.ledger.identity.jobs;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * The purge of old sessions, a background job of identity. Only the worker switches it on
 * ({@code ledger.identity.sessions.purge.enabled}); it needs nothing of identity but its table, in explicit SQL.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "ledger.identity.sessions.purge.enabled", havingValue = "true")
public class SessionPurgeConfiguration {

    @Bean
    SessionPurge sessionPurge(
            JdbcClient jdbc,
            ObservationRegistry observations,
            MeterRegistry meters,
            Clock clock,
            @Value("${ledger.identity.sessions.purge.retention:P7D}") Duration retention) {
        return new SessionPurge(jdbc, observations, meters, clock, retention);
    }
}
