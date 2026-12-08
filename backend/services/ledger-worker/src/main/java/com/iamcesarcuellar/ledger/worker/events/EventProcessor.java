package com.iamcesarcuellar.ledger.worker.events;

import com.iamcesarcuellar.ledger.common.events.ConsumedEvent;
import com.iamcesarcuellar.ledger.common.events.Inbox;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Applies the records of a consumer (ADR 76): it continues the trace an event carries, reads the event, and, in one
 * transaction, marks it in the consumer's inbox and applies its effect; an event marked already has no effect. The records
 * of one read are applied together, in one transaction, when they can be (ADR 260); one by one otherwise. What it cannot
 * apply it reports to the caller, who forwards it to the next retry topic or to the failed topic (ADR 77).
 */
class EventProcessor {

    private static final Logger log = LoggerFactory.getLogger(EventProcessor.class);

    /** How a record ended: applied, a copy of one applied already, of a type the consumer does not take, or not applied. */
    enum Outcome {
        APPLIED,
        DUPLICATE,
        IGNORED,
        FAILED
    }

    /** The outcome, the failure when the event could not be applied, and when the event was recorded, once read. */
    record Result(Outcome outcome, RuntimeException failure, Instant occurredAt) {

        Result(Outcome outcome, RuntimeException failure) {
            this(outcome, failure, null);
        }
    }

    /**
     * The upper bounds of the delay's buckets, in seconds; the objective's threshold, thirty seconds, is one of them
     * (ADR 209).
     */
    static final List<Double> DELAY_BUCKETS = List.of(1.0, 5.0, 10.0, 30.0, 60.0, 300.0);

    private final Inbox inbox;
    private final TransactionTemplate transactions;
    private final JsonMapper mapper;
    private final Drills drills;
    private final ObjectProvider<Tracer> tracer;
    private final ObjectProvider<Propagator> propagator;
    private final MeterRegistry meters;

    EventProcessor(
            Inbox inbox,
            PlatformTransactionManager transactionManager,
            JsonMapper mapper,
            Drills drills,
            ObjectProvider<Tracer> tracer,
            ObjectProvider<Propagator> propagator,
            MeterRegistry meters) {
        this.inbox = inbox;
        this.transactions = new TransactionTemplate(transactionManager);
        this.mapper = mapper;
        this.drills = drills;
        this.tracer = tracer;
        this.propagator = propagator;
        this.meters = meters;
    }

    Result process(ConsumerDefinition consumer, ConsumerRecord<byte[], byte[]> record) {
        Span span = span(consumer, record);
        Tracer current = tracer.getIfAvailable();
        try (Tracer.SpanInScope _ = span == null || current == null ? null : current.withSpan(span)) {
            Result result = apply(consumer, record);
            if (span != null) {
                span.tag("ledger.events.outcome", result.outcome().name().toLowerCase(java.util.Locale.ROOT));
                if (result.failure() != null) {
                    span.error(result.failure());
                }
            }
            if (result.outcome() == Outcome.FAILED) {
                log.warn(
                        "{} could not apply the record at {}-{}@{}: {}",
                        consumer.name(),
                        record.topic(),
                        record.partition(),
                        record.offset(),
                        describe(result.failure()));
            }
            return result;
        } finally {
            if (span != null) {
                span.end();
            }
        }
    }

    /**
     * Applies the records of one read of a partition together (ADR 260): in one transaction, every event is marked in the
     * inbox at once and has its effect, in the records' order; one marked already, or a second time among them, has none.
     * Answers the outcome of each record, or nothing when they cannot be applied together, because one of them cannot be
     * read, is refused by a drill or fails: the transaction is undone, and the caller applies them one by one.
     */
    Optional<List<Result>> together(ConsumerDefinition consumer, List<ConsumerRecord<byte[], byte[]>> records) {
        List<ConsumedEvent> events = new ArrayList<>(records.size());
        Map<UUID, String> types = new LinkedHashMap<>();
        try {
            for (ConsumerRecord<byte[], byte[]> record : records) {
                ConsumedEvent event = ConsumedEvent.parse(mapper, record.value());
                events.add(event);
                if (consumer.handler().takes(event.type())) {
                    drills.check(consumer.name(), event);
                    types.putIfAbsent(event.id(), event.type());
                }
            }
        } catch (RuntimeException apart) {
            return Optional.empty();
        }
        Map<Integer, Applied> applied = new HashMap<>();
        try {
            transactions.executeWithoutResult(status -> {
                Set<UUID> first = new HashSet<>(inbox.firstTimes(consumer.name(), types));
                for (int index = 0; index < records.size(); index++) {
                    ConsumedEvent event = events.get(index);
                    if (!first.remove(event.id())) {
                        continue;
                    }
                    Span span = span(consumer, records.get(index));
                    try (Tracer.SpanInScope _ = inScope(span)) {
                        consumer.handler().apply(event);
                    } finally {
                        applied.put(index, new Applied(span, Instant.now()));
                    }
                }
            });
        } catch (RuntimeException undone) {
            log.warn(
                    "{} could not apply together the {} records it read from {}-{} and applies them one by one: {}",
                    consumer.name(),
                    records.size(),
                    records.getFirst().topic(),
                    records.getFirst().partition(),
                    describe(undone));
            applied.values().forEach(one -> one.end("undone"));
            return Optional.empty();
        }
        List<Result> results = new ArrayList<>(records.size());
        for (int index = 0; index < records.size(); index++) {
            ConsumerRecord<byte[], byte[]> record = records.get(index);
            ConsumedEvent event = events.get(index);
            Applied one = applied.get(index);
            if (one == null) {
                boolean ignored = !consumer.handler().takes(event.type());
                count(consumer, record, ignored ? "ignored" : "duplicate");
                new Applied(span(consumer, record), Instant.now()).end(ignored ? "ignored" : "duplicate");
                results.add(
                        ignored
                                ? new Result(Outcome.IGNORED, null)
                                : new Result(Outcome.DUPLICATE, null, event.occurredAt()));
                continue;
            }
            count(consumer, record, "applied");
            try (Tracer.SpanInScope _ = inScope(one.span())) {
                logApplied(consumer, event);
            }
            one.end("applied");
            results.add(new Result(Outcome.APPLIED, null, event.occurredAt()));
        }
        return Optional.of(results);
    }

    /** An event applied among others, with its span and when its effect was written: its span ends then. */
    private record Applied(Span span, Instant at) {

        void end(String outcome) {
            if (span != null) {
                span.tag("ledger.events.outcome", outcome);
                span.end(ChronoUnit.MICROS.between(Instant.EPOCH, at), TimeUnit.MICROSECONDS);
            }
        }
    }

    private Tracer.SpanInScope inScope(Span span) {
        Tracer current = tracer.getIfAvailable();
        return span == null || current == null ? null : current.withSpan(span);
    }

    private static void logApplied(ConsumerDefinition consumer, ConsumedEvent event) {
        log.info(
                "{} applied {} {} of organization {}",
                consumer.name(),
                event.type(),
                event.id(),
                event.organizationId());
    }

    private Result apply(ConsumerDefinition consumer, ConsumerRecord<byte[], byte[]> record) {
        ConsumedEvent event;
        try {
            event = ConsumedEvent.parse(mapper, record.value());
        } catch (RuntimeException unreadable) {
            return new Result(Outcome.FAILED, unreadable);
        }
        if (!consumer.handler().takes(event.type())) {
            count(consumer, record, "ignored");
            return new Result(Outcome.IGNORED, null);
        }
        try {
            drills.check(consumer.name(), event);
            Boolean applied = transactions.execute(status -> {
                if (!inbox.firstTime(consumer.name(), event.id(), event.type())) {
                    return false;
                }
                consumer.handler().apply(event);
                return true;
            });
            boolean first = Boolean.TRUE.equals(applied);
            count(consumer, record, first ? "applied" : "duplicate");
            if (first) {
                logApplied(consumer, event);
            }
            return new Result(first ? Outcome.APPLIED : Outcome.DUPLICATE, null, event.occurredAt());
        } catch (RuntimeException failed) {
            return new Result(Outcome.FAILED, failed);
        }
    }

    void count(ConsumerDefinition consumer, ConsumerRecord<byte[], byte[]> record, String outcome) {
        Counter.builder("ledger.events.consumed")
                .description("Records consumers took, by consumer, topic and outcome: applied, duplicate (no effect), "
                        + "ignored (a type the consumer does not take), retried and failed")
                .tag("consumer", consumer.name())
                .tag("topic", record.topic())
                .tag("outcome", outcome)
                .register(meters)
                .increment();
    }

    /**
     * How long an event took from its recording, in the transaction that wrote it to the outbox, to its effect in this
     * consumer: the relay's wait, Kafka and any retry included. A rebuild applies old events again on purpose and is not
     * measured (ADR 209).
     */
    void delivered(ConsumerDefinition consumer, Instant occurredAt, Instant now) {
        if (occurredAt == null) {
            return;
        }
        Duration delay = Duration.between(occurredAt, now);
        Timer.builder("ledger.events.delivery.delay")
                .description("From an event's recording to its effect in a consumer, outside a rebuild")
                .tag("consumer", consumer.name())
                .serviceLevelObjectives(DELAY_BUCKETS.stream()
                        .map(seconds -> Duration.ofMillis(Math.round(seconds * 1000)))
                        .toArray(Duration[]::new))
                .register(meters)
                .record(delay.isNegative() ? Duration.ZERO : delay);
    }

    /** A consumer span that continues the trace of the record, when it carries one. */
    private Span span(ConsumerDefinition consumer, ConsumerRecord<byte[], byte[]> record) {
        Tracer current = tracer.getIfAvailable();
        Propagator propagation = propagator.getIfAvailable();
        if (current == null || propagation == null) {
            return null;
        }
        String traceparent = header(record, "traceparent");
        Span.Builder builder = traceparent == null
                ? current.spanBuilder()
                : propagation.extract(Map.of("traceparent", traceparent), (carrier, key) -> carrier.get(key));
        String eventId = header(record, "event-id");
        return builder.name("process " + record.topic())
                .kind(Span.Kind.CONSUMER)
                .tag("messaging.system", "kafka")
                .tag("messaging.destination.name", record.topic())
                .tag("messaging.consumer.group.name", consumer.groupId())
                .tag("messaging.message.id", eventId == null ? "unknown" : eventId)
                .start();
    }

    static String header(ConsumerRecord<byte[], byte[]> record, String name) {
        Header header = record.headers().lastHeader(name);
        return header == null || header.value() == null ? null : new String(header.value(), StandardCharsets.UTF_8);
    }

    static String describe(Throwable failure) {
        if (failure == null) {
            return "";
        }
        // The deepest cause, within a bound: a chain of causes may loop back on itself.
        Throwable cause = failure;
        int depth = 0;
        while (cause.getCause() != null && depth < 32) {
            cause = cause.getCause();
            depth++;
        }
        String text = failure.getClass().getSimpleName() + ": " + failure.getMessage();
        if (depth > 0) {
            text += " (" + cause.getClass().getSimpleName() + ": " + cause.getMessage() + ")";
        }
        return text.length() > 500 ? text.substring(0, 500) : text;
    }
}
