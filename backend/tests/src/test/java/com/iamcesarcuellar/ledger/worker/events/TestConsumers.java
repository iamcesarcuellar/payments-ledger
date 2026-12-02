package com.iamcesarcuellar.ledger.worker.events;

import com.iamcesarcuellar.ledger.common.events.ConsumedEvent;
import com.iamcesarcuellar.ledger.common.events.EventCatalog;
import com.iamcesarcuellar.ledger.common.events.Inbox;
import com.iamcesarcuellar.ledger.ledger.projection.MovementProjection;
import com.iamcesarcuellar.ledger.reconciliation.internal.LedgerSide;
import com.iamcesarcuellar.ledger.webhooks.internal.WebhookIntake;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.json.JsonMapper;

/**
 * The worker's three consumers of events, with the worker's own processor (its inbox in the effect's transaction, ADR 76),
 * for the tests' publisher: the record a consumer reads from Kafka is handed to it here directly, with the same bytes the
 * relay would publish. What Kafka adds (partitions, offsets, retry topics) is tested with real Kafka by the stack under
 * test (ADR 143).
 */
public final class TestConsumers {

    /** How one consumer ended with one record. */
    public record Outcome(String consumer, String outcome, RuntimeException failure) {}

    private final EventProcessor processor;
    private final List<ConsumerDefinition> consumers;

    public TestConsumers(ApplicationContext context) {
        Inbox inbox = context.getBean(Inbox.class);
        JsonMapper mapper = context.getBean(JsonMapper.class);
        this.processor = new EventProcessor(
                inbox,
                context.getBean(PlatformTransactionManager.class),
                mapper,
                new Drills(false),
                context.getBeanProvider(Tracer.class),
                context.getBeanProvider(Propagator.class),
                context.getBean(MeterRegistry.class));
        MovementProjection projection = context.getBean(MovementProjection.class);
        WebhookIntake webhooks = context.getBean(WebhookIntake.class);
        LedgerSide ledgerSide = context.getBean(LedgerSide.class);
        this.consumers = List.of(
                new ConsumerDefinition(
                        MovementProjection.CONSUMER,
                        List.of(EventCatalog.MOVEMENTS.name()),
                        handler(projection::takes, projection::apply),
                        null),
                new ConsumerDefinition(
                        "webhooks",
                        List.of(
                                EventCatalog.PAYMENTS.name(),
                                EventCatalog.PAYOUTS.name(),
                                EventCatalog.RECONCILIATION.name()),
                        handler(webhooks::takes, webhooks::accept),
                        null),
                new ConsumerDefinition(
                        LedgerSide.CONSUMER,
                        List.of(EventCatalog.MOVEMENTS.name()),
                        handler(ledgerSide::takes, ledgerSide::apply),
                        null));
    }

    /** Hands one published event to every consumer that reads its topic; answers how each ended. */
    public List<Outcome> deliver(String topic, String key, String message) {
        List<Outcome> outcomes = new ArrayList<>();
        for (ConsumerDefinition consumer : consumers) {
            if (!consumer.sourceTopics().contains(topic)) {
                continue;
            }
            ConsumerRecord<byte[], byte[]> record = new ConsumerRecord<>(
                    topic, 0, 0L, key.getBytes(StandardCharsets.UTF_8), message.getBytes(StandardCharsets.UTF_8));
            EventProcessor.Result result = processor.process(consumer, record);
            outcomes.add(new Outcome(consumer.name(), result.outcome().name(), result.failure()));
        }
        return outcomes;
    }

    private static ConsumerDefinition.Handler handler(
            java.util.function.Predicate<String> takes, java.util.function.Consumer<ConsumedEvent> apply) {
        return new ConsumerDefinition.Handler() {
            @Override
            public boolean takes(String type) {
                return takes.test(type);
            }

            @Override
            public void apply(ConsumedEvent event) {
                apply.accept(event);
            }
        };
    }
}
