package com.iamcesarcuellar.ledger.common.invariants;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.json.JsonMapper;

/**
 * The common piece of the invariants (ADR 115), in the API (which evaluates on request) and in the worker (whose job
 * evaluates on its own and whose management endpoint the make target calls). The checks are the modules' own beans.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnClass(name = "org.springframework.jdbc.core.simple.JdbcClient")
public class InvariantsConfiguration {

    @Bean
    InvariantSettings invariantSettings(
            @Value("${ledger.invariants.example-limit:10}") int exampleLimit,
            @Value("${ledger.invariants.lease:PT5M}") Duration lease,
            @Value("${ledger.invariants.statement-timeout:PT2M}") Duration statementTimeout,
            @Value("${ledger.invariants.request-wait:PT10S}") Duration requestWait,
            @Value("${ledger.events.outbox.retention:P7D}") Duration outboxRetention,
            @Value("${ledger.invariants.horizon-margin:PT1H}") Duration horizonMargin) {
        return new InvariantSettings(
                exampleLimit, lease, statementTimeout, requestWait, outboxRetention, horizonMargin);
    }

    @Bean
    InvariantStore invariantStore(JdbcClient jdbc, JsonMapper json) {
        return new InvariantStore(jdbc, json);
    }

    @Bean
    InvariantEvaluator invariantEvaluator(
            List<InvariantCheck> checks,
            InvariantStore store,
            JdbcClient jdbc,
            PlatformTransactionManager transactions,
            InvariantSettings settings,
            MeterRegistry meters,
            ObservationRegistry observations,
            Clock clock) {
        return new InvariantEvaluator(checks, store, jdbc, transactions, settings, meters, observations, clock);
    }
}
