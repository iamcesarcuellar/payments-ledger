package com.iamcesarcuellar.ledger.webhooks.internal;

import com.iamcesarcuellar.ledger.common.environment.ExampleSecretsGuard;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * The properties of webhooks, read by the API (destinations and resends) and by the worker (intake and sender), and the
 * policy of where a webhook may go, which both apply (ADR 170).
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(WebhooksProperties.class)
public class WebhooksConfiguration {

    @Bean
    DestinationPolicy destinationPolicy(WebhooksProperties properties, Environment environment) {
        return new DestinationPolicy(
                properties.internalReceivers(), environment.getProperty(ExampleSecretsGuard.ENVIRONMENT));
    }
}
