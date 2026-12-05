package com.iamcesarcuellar.ledger.tests.stack;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.common.telemetry.MoneyOperations;
import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Await;
import com.iamcesarcuellar.ledger.testing.Stack;
import com.iamcesarcuellar.ledger.testing.StackScenario;
import com.iamcesarcuellar.ledger.testing.Telemetry;
import com.iamcesarcuellar.ledger.testing.Telemetry.Span;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * One trace crosses a payment's whole path (ADR 210): the rail's request to the API, the transaction in the database, the
 * row of the outbox it wrote, the relay's message to Kafka and the consumers that apply it. A real payment through the
 * simulated rail, twice: once as the relay sends its event at once, and once with the event's lane held, as a relay holds
 * it, so that a later event of another lane is sent first and this one only after. Each time the test finds the trace in
 * the stack's own Tempo and requires every one of its spans, each the child of the one before. A measurement of the money
 * operations leads to a trace by its exemplar, and the consumer's log line carries the trace's identifier (Loki).
 */
@Tag("stack")
class TraceTest {

    private record Written(String eventId, String traceparent) {}

    @Test
    void aPaymentIsOneTraceFromItsRequestThroughTheOutboxAndKafkaToItsConsumers() throws Exception {
        Instant began = Instant.now();
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet merchant = FlowsTest.merchant(organization);
        String key = StackScenario.mobileKey(api, merchant);

        // At once: the relay sends the merchant's movement as soon as the payment is written. Its trace is looked for
        // in Tempo after the second payment's, while the collector waits to decide on both.
        StackScenario.pay(api, key, 25_000);
        Written atOnce = movementOf(organization.id, merchant.accountId());
        Await.until(
                "the payment's movement sent at once, before its lane is held",
                StackScenario.WAIT,
                () -> publishedAt(atOnce.eventId()).isPresent());

        // Later: the merchant's lane is held while the payment is written, and a later event of another lane goes
        // first.
        int lane = lane(merchant.accountId());
        Written later;
        OffsetDateTime overtakenAt;
        try (Connection holder = DriverManager.getConnection(
                "jdbc:postgresql://postgres:5432/ledger?ApplicationName=payments-ledger-stack-tests",
                "ledger",
                System.getenv().getOrDefault("LEDGER_DB_PASSWORD", "ledger-local-only"))) {
            holder.setAutoCommit(false);
            try (PreparedStatement hold =
                    holder.prepareStatement("SELECT lane FROM common.outbox_lanes WHERE lane = ? FOR UPDATE")) {
                hold.setInt(1, lane);
                hold.executeQuery().close();
            }
            StackScenario.pay(api, key, 35_000);
            later = movementOf(organization.id, merchant.accountId());
            assertThat(later.eventId()).isNotEqualTo(atOnce.eventId());
            TestOrg.Wallet other = organization.wallet("customer");
            while (lane(other.accountId()) == lane) {
                other = organization.wallet("customer");
            }
            organization.fund(other, 1_000);
            UUID otherAccount = other.accountId();
            overtakenAt = Await.value(
                    "an event written after the payment's, in another lane, sent while the merchant's lane is held",
                    StackScenario.WAIT,
                    () -> publishedAt(organization.id, otherAccount).orElse(null));
            assertThat(publishedAt(later.eventId()))
                    .as("the payment's movement, while its lane is held")
                    .isEmpty();
            holder.commit();
        }
        List<Span> first = chain(atOnce, "at once");
        List<Span> second = chain(later, "later");
        long overtaken = ChronoUnit.NANOS.between(Instant.EPOCH, overtakenAt.toInstant());
        assertThat(second.stream()
                        .filter(span -> span.kind().equals("PRODUCER")
                                && span.attribute("messaging.message.id").equals(later.eventId()))
                        .mapToLong(Span::startNanos)
                        .min()
                        .orElseThrow())
                .as("the relay's span of the payment's movement starts after the later event was sent")
                .isGreaterThan(overtaken);

        // From a measurement to a trace: the money operations' measurement keeps exemplars, and they name traces Tempo
        // has.
        String exemplar = Await.value(
                "an exemplar of the rail's requests that names a trace Tempo has",
                StackScenario.WAIT,
                () -> exemplarTraces(began).stream()
                        .filter(trace -> Telemetry.trace(trace).stream()
                                .anyMatch(span -> span.kind().equals("SERVER")))
                        .findFirst()
                        .orElse(null));
        // From the trace to its logs: the consumer's line about the movement carries the trace's identifier.
        String traceId = Telemetry.traceId(atOnce.traceparent());
        String line = Await.value(
                "the movements projection's log line about the movement, with trace " + traceId,
                StackScenario.WAIT,
                () -> Telemetry.logs("{service_name=\"ledger-worker\"} | trace_id=\"" + traceId + "\"", began).stream()
                        .filter(text -> text.contains("applied movement.recorded " + atOnce.eventId()))
                        .findFirst()
                        .orElse(null));

        System.out.println("trace: a payment's movement sent at once, trace " + traceId + ": " + describe(first));
        System.out.println("trace: a payment's movement sent after a later event, trace "
                + Telemetry.traceId(later.traceparent()) + ": " + describe(second));
        System.out.println("trace: an exemplar of the rail's requests led to trace " + exemplar
                + "; the consumer's log line of trace " + traceId + " in Loki: " + line);
    }

    /** The trace of an event, once Tempo has its request, its relay's message and a consumer; checked span by span. */
    private static List<Span> chain(Written event, String how) {
        String traceId = Telemetry.traceId(event.traceparent());
        String writer = event.traceparent().split("-", -1)[2];
        List<Span> spans = Await.value(
                "trace " + traceId + " of the merchant's movement sent " + how + ", with its request, its relay's"
                        + " message and its consumers, in the stack's Tempo",
                StackScenario.WAIT,
                () -> {
                    List<Span> found = Telemetry.trace(traceId);
                    boolean request =
                            found.stream().anyMatch(span -> span.kind().equals("SERVER"));
                    boolean written = found.stream().anyMatch(span -> span.id().equals(writer));
                    boolean sent = found.stream()
                            .anyMatch(span -> span.kind().equals("PRODUCER")
                                    && span.attribute("messaging.message.id").equals(event.eventId()));
                    boolean consumed = found.stream()
                            .anyMatch(span -> span.kind().equals("CONSUMER")
                                    && span.attribute("messaging.message.id").equals(event.eventId()));
                    return request && written && sent && consumed ? found : null;
                });
        Map<String, Span> byId = new HashMap<>();
        spans.forEach(span -> byId.put(span.id(), span));

        // A payment's trace holds more than one request of the rail to the API (the order, then its status): the one
        // that matters is the request the event was written in, the nearest of the API's requests above the writing
        // span.
        assertThat(byId)
                .as("the span that wrote the event, named by its traceparent")
                .containsKey(writer);
        Span nearest = null;
        for (Span at = byId.get(writer); at != null && nearest == null; at = byId.get(at.parent())) {
            if (at.kind().equals("SERVER") && at.service().equals("ledger-api")) {
                nearest = at;
            }
        }
        assertThat(nearest)
                .as("the request of the API the event was written in, in " + spans)
                .isNotNull();
        Span request = nearest;
        assertThat(request.attribute("http.request.method")).isEqualTo("POST");
        assertThat(request.attribute("http.route"))
                .as("the request is an operation that moves money, sent by the rail")
                .startsWith("/rail/v1/")
                .isIn(MoneyOperations.ROUTES);
        List<Span> statements = spans.stream()
                .filter(span -> span.service().equals("ledger-api")
                        && span.attribute("jdbc.query[0]").length() > 0)
                .filter(span -> descends(span, request, byId))
                .toList();
        assertThat(statements).as("the statements of the request's transaction").isNotEmpty();
        assertThat(statements)
                .as("the statement that wrote the row of the outbox, inside the request")
                .anyMatch(span -> span.attribute("jdbc.query[0]").contains("INSERT INTO common.outbox "));

        List<Span> producers = spans.stream()
                .filter(span -> span.kind().equals("PRODUCER")
                        && span.attribute("messaging.message.id").equals(event.eventId()))
                .toList();
        assertThat(producers).as("the relay's message to Kafka").isNotEmpty();
        assertThat(producers).allSatisfy(producer -> {
            assertThat(producer.service()).isEqualTo("ledger-api");
            assertThat(producer.name()).isEqualTo("publish ledger.movements.v1");
            assertThat(producer.parent())
                    .as("the relay continues the trace of the row")
                    .isEqualTo(writer);
        });
        List<Span> consumers = spans.stream()
                .filter(span -> span.kind().equals("CONSUMER")
                        && span.attribute("messaging.message.id").equals(event.eventId()))
                .toList();
        assertThat(consumers).allSatisfy(consumer -> {
            assertThat(consumer.service()).isEqualTo("ledger-worker");
            assertThat(consumer.name()).isEqualTo("process ledger.movements.v1");
            assertThat(producers)
                    .as("the consumer continues the relay's message")
                    .anyMatch(producer -> producer.id().equals(consumer.parent()));
        });
        return spans;
    }

    /** Whether a span is the given ancestor or one of its descendants. */
    private static boolean descends(Span span, Span ancestor, Map<String, Span> byId) {
        Span at = span;
        for (int depth = 0; at != null && depth < 64; depth++) {
            if (at.id().equals(ancestor.id())) {
                return true;
            }
            at = byId.get(at.parent());
        }
        return false;
    }

    private static String describe(List<Span> spans) {
        List<String> parts = new ArrayList<>();
        int statements = 0;
        for (Span span : spans.stream()
                .sorted(Comparator.comparingLong(Span::startNanos))
                .toList()) {
            if (span.attribute("jdbc.query[0]").length() > 0) {
                statements++;
                continue;
            }
            String what = span.attribute("http.route").isEmpty()
                    ? span.attribute("messaging.consumer.group.name")
                    : span.attribute("http.route");
            parts.add(span + (what.isEmpty() ? "" : " [" + what + "]"));
        }
        return String.join(" -> ", parts) + "; and " + statements + " statements to the database";
    }

    private static Written movementOf(UUID organization, UUID account) {
        return Stack.jdbc()
                .sql("""
                        SELECT event_id::text, traceparent FROM common.outbox
                        WHERE organization_id = :org AND event_type = 'movement.recorded' AND event_key = :account
                        ORDER BY position DESC LIMIT 1""")
                .param("org", organization)
                .param("account", account)
                .query((rs, row) -> new Written(rs.getString(1), rs.getString(2)))
                .single();
    }

    private static int lane(UUID key) {
        return Stack.jdbc()
                .sql("SELECT get_byte(uuid_send(:key), 15) % 8")
                .param("key", key)
                .query(Integer.class)
                .single();
    }

    /** When the movement of an account (it has only one) was sent; empty while it waits. */
    private static Optional<OffsetDateTime> publishedAt(UUID organization, UUID account) {
        return Stack.jdbc()
                .sql("""
                        SELECT published_at FROM common.outbox
                        WHERE organization_id = :org AND event_type = 'movement.recorded' AND event_key = :account
                            AND published_at IS NOT NULL
                        ORDER BY position DESC LIMIT 1""")
                .param("org", organization)
                .param("account", account)
                .query(OffsetDateTime.class)
                .optional();
    }

    private static Optional<OffsetDateTime> publishedAt(String eventId) {
        return Stack.jdbc()
                .sql("SELECT published_at FROM common.outbox WHERE event_id = :id AND published_at IS NOT NULL")
                .param("id", UUID.fromString(eventId))
                .query(OffsetDateTime.class)
                .optional();
    }

    /** The traces the exemplars of the rail's requests name, since the test began. */
    private static List<String> exemplarTraces(Instant began) {
        List<String> traces = new ArrayList<>();
        JsonNode series = Telemetry.exemplars(
                "http_server_request_duration_seconds_bucket{http_request_method=\"POST\",http_route=~\"/rail/v1/.*\"}",
                began,
                Instant.now());
        for (JsonNode one : series) {
            for (JsonNode exemplar : one.path("exemplars")) {
                String trace = exemplar.path("labels").path("trace_id").asString("");
                if (!trace.isEmpty()) {
                    traces.add(trace);
                }
            }
        }
        return traces;
    }
}
