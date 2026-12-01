package com.iamcesarcuellar.ledger.api.events;

import com.iamcesarcuellar.ledger.common.events.OutboxStore;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import java.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;

/** The relay of the outbox, switched on in the API ({@code ledger.events.relay.enabled}). */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "ledger.events.relay.enabled", havingValue = "true")
@EnableConfigurationProperties(RelaySettings.class)
class RelayConfiguration {

    @Bean
    TopicDeclarations topicDeclarations(RelaySettings settings) {
        return new TopicDeclarations(settings);
    }

    @Bean
    OutboxRelay outboxRelay(
            OutboxStore store,
            RelaySettings settings,
            TopicDeclarations topics,
            PlatformTransactionManager transactionManager,
            JdbcClient jdbc,
            ObjectProvider<Tracer> tracer,
            ObjectProvider<Propagator> propagator,
            MeterRegistry meters,
            Clock clock) {
        return new OutboxRelay(
                store,
                settings,
                settings::newProducer,
                topics::ensure,
                transactionManager,
                jdbc,
                tracer,
                propagator,
                meters,
                clock);
    }
}
