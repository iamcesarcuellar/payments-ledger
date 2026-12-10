package com.iamcesarcuellar.ledger.common.events;

import com.iamcesarcuellar.ledger.common.events.EventCatalog.EventType;
import com.iamcesarcuellar.ledger.common.ids.Ids;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

/**
 * Writes an event into the outbox, in the transaction of the fact it tells (ADR 70). It is the only way a module
 * publishes anything: no module talks to Kafka, only the relay does. The caller's transaction must exist and be a
 * writing one, so the event and its fact commit or roll back together: a transaction that fails leaves no event, and no
 * fact commits without its event.
 *
 * <p>The event is stored whole, as it is published: an envelope with its identifier (a UUID version 7 of the instant it
 * was written), its type, the version of its schema, that instant, the organization, its key (an account but for the
 * exceptions {@link EventCatalog} names) and the trace context of whoever produced it, around a body in JSON that carries
 * identifiers, statuses, reasons and amounts in minor units, and never a person's name, an identity document or a bank
 * account number.
 */
public class Outbox {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(Outbox.class);

    /** The envelope of every event, in this order. */
    public record Envelope(
            UUID id,
            String type,
            int schemaVersion,
            Instant occurredAt,
            UUID organizationId,
            UUID key,
            String traceparent,
            Object data) {}

    private final JdbcClient jdbc;
    private final JsonMapper mapper;
    private final Traceparents traceparents;
    private final MeterRegistry meters;
    private final Clock clock;

    public Outbox(JdbcClient jdbc, JsonMapper mapper, Traceparents traceparents, MeterRegistry meters, Clock clock) {
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.traceparents = traceparents;
        this.meters = meters;
        this.clock = clock;
    }

    /**
     * Writes the event in the caller's transaction and returns its identifier. {@code key} is what the event keeps its
     * order by, an account but for the exceptions {@link EventCatalog} names; {@code data} is the event's body,
     * serialized as JSON in its declared order.
     */
    public UUID append(EventType type, UUID organizationId, UUID key, Object data) {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(organizationId, "organizationId");
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(data, "data");
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || TransactionSynchronizationManager.isCurrentTransactionReadOnly()) {
            throw new IllegalStateException("An event is written in the writing transaction of its fact");
        }
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        UUID id = Ids.newId(now);
        String traceparent = traceparents.current();
        String message = mapper.writeValueAsString(
                new Envelope(id, type.name(), type.version(), now, organizationId, key, traceparent, data));
        jdbc.sql("""
                        INSERT INTO common.outbox (event_id, topic, event_type, schema_version, organization_id, event_key,
                            occurred_at, traceparent, message)
                        VALUES (:id, :topic, :type, :version, :organizationId, :key, :occurredAt, :traceparent, :message)""")
                .param("id", id)
                .param("topic", type.topic().name())
                .param("type", type.name())
                .param("version", type.version())
                .param("organizationId", organizationId)
                .param("key", key)
                .param("occurredAt", OffsetDateTime.ofInstant(now, ZoneOffset.UTC))
                .param("traceparent", traceparent, java.sql.Types.VARCHAR)
                .param("message", message)
                .update();
        written().add(new Written(id, type));
        return id;
    }

    private record Written(UUID id, EventType type) {}

    /** What the transaction keeps under this outbox: a type of its own, so that reading it back is a checked cast. */
    private record WrittenInTransaction(java.util.List<Written> list) {}

    /**
     * The events this transaction wrote, kept until it ends: on commit they are counted and logged once, in the trace of
     * whoever produced them, so that a request's log line names the events it left.
     */
    private java.util.List<Written> written() {
        Object bound = TransactionSynchronizationManager.getResource(this);
        if (bound != null) {
            return ((WrittenInTransaction) bound).list();
        }
        java.util.List<Written> list = new java.util.ArrayList<>();
        TransactionSynchronizationManager.bindResource(this, new WrittenInTransaction(list));
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                for (Written event : list) {
                    Counter.builder("ledger.events.outbox.written")
                            .description(
                                    "Events written into the outbox with their fact, by topic and type (counted on commit)")
                            .tag("topic", event.type().topic().name())
                            .tag("type", event.type().name())
                            .register(meters)
                            .increment();
                }
                log.info(
                        "Wrote {} events with their facts: {}",
                        list.size(),
                        list.stream()
                                        .map(event -> event.type().name() + " " + event.id())
                                        .limit(10)
                                        .collect(java.util.stream.Collectors.joining(", "))
                                + (list.size() > 10 ? ", and " + (list.size() - 10) + " more" : ""));
            }

            @Override
            public void afterCompletion(int status) {
                TransactionSynchronizationManager.unbindResourceIfPossible(Outbox.this);
            }
        });
        return list;
    }
}
