package com.iamcesarcuellar.ledger.worker.events;

import com.iamcesarcuellar.ledger.common.events.ConsumedEvent;
import com.iamcesarcuellar.ledger.common.events.ConsumerLagStore;
import com.iamcesarcuellar.ledger.common.events.EventCatalog;
import com.iamcesarcuellar.ledger.common.events.Inbox;
import com.iamcesarcuellar.ledger.ledger.projection.MovementProjection;
import com.iamcesarcuellar.ledger.reconciliation.internal.LedgerSide;
import com.iamcesarcuellar.ledger.webhooks.internal.WebhookIntake;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import java.time.Clock;
import java.util.List;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * The worker's consumers of events (ADR 76): the movements projection, from the movements topic; webhooks, from the
 * payments, payouts and reconciliation topics; and the ledger's side of reconciliation, from the movements topic too
 * (ADR 91). Each applies an event in one transaction with its mark in the inbox. Switched on by
 * {@code ledger.events.consumers.enabled}, which only the worker sets.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "ledger.events.consumers.enabled", havingValue = "true")
@EnableConfigurationProperties(ConsumerSettings.class)
class WorkerEventsConfiguration {

    @Bean
    Drills drills(ConsumerSettings settings) {
        return new Drills(settings.drills());
    }

    @Bean
    EventProcessor eventProcessor(
            Inbox inbox,
            PlatformTransactionManager transactionManager,
            JsonMapper mapper,
            Drills drills,
            ObjectProvider<Tracer> tracer,
            ObjectProvider<Propagator> propagator,
            MeterRegistry meters) {
        return new EventProcessor(inbox, transactionManager, mapper, drills, tracer, propagator, meters);
    }

    @Bean
    ConsumerRuntime consumerRuntime(
            ConsumerSettings settings,
            EventProcessor processor,
            MovementProjection projection,
            WebhookIntake webhooks,
            LedgerSide ledgerSide,
            Inbox inbox,
            PlatformTransactionManager transactionManager,
            JsonMapper mapper,
            Clock clock) {
        TransactionTemplate transactions = new TransactionTemplate(transactionManager);
        ConsumerDefinition movements = new ConsumerDefinition(
                MovementProjection.CONSUMER,
                List.of(EventCatalog.MOVEMENTS.name()),
                new ConsumerDefinition.Handler() {
                    @Override
                    public boolean takes(String type) {
                        return projection.takes(type);
                    }

                    @Override
                    public void apply(ConsumedEvent event) {
                        projection.apply(event);
                    }
                },
                new ConsumerDefinition.Rebuild() {
                    @Override
                    public void start(String targets) {
                        transactions.executeWithoutResult(status -> {
                            projection.startRebuild(targets);
                            inbox.forget(MovementProjection.CONSUMER);
                        });
                    }

                    @Override
                    public void finish() {
                        projection.finishRebuild();
                    }

                    @Override
                    public String targets() {
                        return projection.state().rebuilding()
                                ? projection.state().rebuildTargets()
                                : null;
                    }
                });
        ConsumerDefinition deliveries = new ConsumerDefinition(
                "webhooks",
                List.of(EventCatalog.PAYMENTS.name(), EventCatalog.PAYOUTS.name(), EventCatalog.RECONCILIATION.name()),
                new ConsumerDefinition.Handler() {
                    @Override
                    public boolean takes(String type) {
                        return webhooks.takes(type);
                    }

                    @Override
                    public void apply(ConsumedEvent event) {
                        webhooks.accept(event);
                    }
                },
                null);
        // The ledger's side of reconciliation (ADR 91): a second group on the movements topic, from its start.
        ConsumerDefinition clearing = new ConsumerDefinition(
                LedgerSide.CONSUMER,
                List.of(EventCatalog.MOVEMENTS.name()),
                new ConsumerDefinition.Handler() {
                    @Override
                    public boolean takes(String type) {
                        return ledgerSide.takes(type);
                    }

                    @Override
                    public void apply(ConsumedEvent event) {
                        ledgerSide.apply(event);
                    }
                },
                null);
        List<ConsumerDefinition> all = List.of(movements, deliveries, clearing);
        List<String> unknown = settings.names().stream()
                .filter(name ->
                        all.stream().noneMatch(definition -> definition.name().equals(name)))
                .toList();
        if (!unknown.isEmpty()) {
            throw new IllegalStateException(
                    "ledger.events.consumers.names names consumers the worker does not have: " + unknown + "; it has "
                            + all.stream().map(ConsumerDefinition::name).toList());
        }
        // A worker may run some of the consumers only (ADR 144): each group then lives in the instances that run it.
        return new ConsumerRuntime(
                all.stream()
                        .filter(definition -> settings.runs(definition.name()))
                        .toList(),
                settings,
                processor,
                mapper,
                clock);
    }

    @Bean
    LagMonitor lagMonitor(
            ConsumerRuntime runtime,
            ConsumerSettings settings,
            ConsumerLagStore store,
            MovementProjection projection,
            MeterRegistry meters,
            Clock clock) {
        return new LagMonitor(runtime, settings, store, projection, meters, clock);
    }

    @Bean
    EventsEndpoint eventsEndpoint(ConsumerRuntime runtime, MovementProjection projection, Drills drills) {
        return new EventsEndpoint(runtime, projection, drills);
    }
}
