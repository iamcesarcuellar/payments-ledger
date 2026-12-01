package com.iamcesarcuellar.ledger.common.events;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import io.micrometer.tracing.Tracer;
import java.time.Clock;
import java.time.Duration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.json.JsonMapper;

/**
 * The outbox, the inbox and the consumers' measured lag, in the services that scan this package: the API (which writes
 * events and runs the relay) and the worker (which writes events from its jobs, consumes them and purges the outbox).
 * The rail simulator does not scan it. Only the worker purges ({@code ledger.events.outbox.purge.enabled}).
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnClass(name = "org.springframework.jdbc.core.simple.JdbcClient")
public class EventsConfiguration {

    @Bean
    Traceparents traceparents(ObjectProvider<Tracer> tracer) {
        return new Traceparents(tracer);
    }

    @Bean
    Outbox outbox(JdbcClient jdbc, JsonMapper mapper, Traceparents traceparents, MeterRegistry meters, Clock clock) {
        return new Outbox(jdbc, mapper, traceparents, meters, clock);
    }

    @Bean
    OutboxStore outboxStore(JdbcClient jdbc) {
        return new OutboxStore(jdbc);
    }

    @Bean
    Inbox inbox(JdbcClient jdbc, Clock clock) {
        return new Inbox(jdbc, clock);
    }

    @Bean
    ConsumerLagStore consumerLagStore(JdbcClient jdbc, NamedParameterJdbcTemplate batches) {
        return new ConsumerLagStore(jdbc, batches);
    }

    @Bean
    @ConditionalOnProperty(name = "ledger.events.outbox.purge.enabled", havingValue = "true")
    OutboxPurge outboxPurge(
            OutboxStore store,
            ObservationRegistry observations,
            MeterRegistry meters,
            Clock clock,
            @Value("${ledger.events.outbox.retention:P7D}") Duration retention) {
        return new OutboxPurge(store, observations, meters, clock, retention);
    }
}
