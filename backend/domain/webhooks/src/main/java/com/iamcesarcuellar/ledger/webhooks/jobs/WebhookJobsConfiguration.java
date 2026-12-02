package com.iamcesarcuellar.ledger.webhooks.jobs;

import com.iamcesarcuellar.ledger.common.secrets.SecretBox;
import com.iamcesarcuellar.ledger.webhooks.internal.DeliveryService;
import com.iamcesarcuellar.ledger.webhooks.internal.DestinationPolicy;
import com.iamcesarcuellar.ledger.webhooks.internal.WebhookTransport;
import com.iamcesarcuellar.ledger.webhooks.internal.WebhooksProperties;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import java.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The sender of webhook deliveries, a background job. Only the worker switches it on ({@code ledger.webhooks.jobs.enabled});
 * the API never calls a destination.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "ledger.webhooks.jobs.enabled", havingValue = "true")
public class WebhookJobsConfiguration {

    /** The one way a webhook leaves (ADR 170): closed with the service. */
    @Bean
    WebhookTransport webhookTransport(DestinationPolicy policy, WebhooksProperties properties) {
        return new WebhookTransport(policy, properties.timeout(), properties.maxResponseBytes());
    }

    @Bean
    DeliverySender deliverySender(
            DeliveryService deliveries,
            WebhooksProperties properties,
            ObjectProvider<Tracer> tracer,
            ObjectProvider<Propagator> propagator,
            Clock clock,
            com.iamcesarcuellar.ledger.common.jobs.JobRuns runs,
            WebhookTransport transport,
            SecretBox box) {
        return new DeliverySender(deliveries, properties, tracer, propagator, clock, runs, transport, box);
    }
}
