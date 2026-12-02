package com.iamcesarcuellar.ledger.webhooks.jobs;

import com.iamcesarcuellar.ledger.common.jobs.JobRuns;
import com.iamcesarcuellar.ledger.common.secrets.SecretBox;
import com.iamcesarcuellar.ledger.webhooks.internal.Delivery;
import com.iamcesarcuellar.ledger.webhooks.internal.DeliveryRepository.Due;
import com.iamcesarcuellar.ledger.webhooks.internal.DeliveryService;
import com.iamcesarcuellar.ledger.webhooks.internal.DeliveryService.AttemptResult;
import com.iamcesarcuellar.ledger.webhooks.internal.EndpointRepository;
import com.iamcesarcuellar.ledger.webhooks.internal.WebhookSignatures;
import com.iamcesarcuellar.ledger.webhooks.internal.WebhookTransport;
import com.iamcesarcuellar.ledger.webhooks.internal.WebhooksProperties;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Sends the deliveries whose attempt is due (ADR 81). It takes a batch in a short transaction, sends each delivery on a
 * virtual thread of its own, outside any transaction and within the timeout, and records each attempt in a short
 * transaction of its own. Every request carries the event as its body and the event's identifier, the attempt's instant
 * and the signature in headers; no trace context goes to the destination. The attempt's span continues the trace of the
 * event, so one operation is followed from the request that produced the event to its delivery.
 */
class DeliverySender {

    private static final Logger log = LoggerFactory.getLogger(DeliverySender.class);

    /** What an attempt that did not reach its destination records, whatever the reason. */
    static final String UNREACHABLE = "The destination could not be reached.";

    private final DeliveryService deliveries;
    private final JobRuns runs;
    private final WebhooksProperties properties;
    private final ObjectProvider<Tracer> tracer;
    private final ObjectProvider<Propagator> propagator;
    private final Clock clock;
    private final WebhookTransport transport;
    private final SecretBox box;

    DeliverySender(
            DeliveryService deliveries,
            WebhooksProperties properties,
            ObjectProvider<Tracer> tracer,
            ObjectProvider<Propagator> propagator,
            Clock clock,
            JobRuns runs,
            WebhookTransport transport,
            SecretBox box) {
        this.box = box;
        this.runs = runs;
        this.deliveries = deliveries;
        this.properties = properties;
        this.tracer = tracer;
        this.propagator = propagator;
        this.clock = clock;
        this.transport = transport;
    }

    @Scheduled(
            initialDelayString = "${ledger.webhooks.jobs.initial-delay:PT5S}",
            fixedDelayString = "${ledger.webhooks.jobs.interval:PT1S}")
    void sendDue() {
        try {
            sendBatches();
            runs.succeeded(WebhookJobsHealth.NAME);
        } catch (RuntimeException failed) {
            runs.failed(WebhookJobsHealth.NAME, failed);
            throw failed;
        }
    }

    private void sendBatches() {
        List<Due> due;
        do {
            due = deliveries.takeDue(properties.batchSize());
            if (due.isEmpty()) {
                return;
            }
            try (ExecutorService sending = Executors.newVirtualThreadPerTaskExecutor()) {
                List<Future<?>> sent = due.stream()
                        .<Future<?>>map(one -> sending.submit(() -> attempt(one)))
                        .toList();
                for (Future<?> future : sent) {
                    try {
                        future.get();
                    } catch (Exception failed) {
                        log.warn("A webhook attempt could not be recorded: {}", failed.getMessage());
                    }
                }
            }
        } while (due.size() == properties.batchSize());
    }

    /** One attempt of one delivery, and its record. */
    private void attempt(Due due) {
        Delivery delivery = due.delivery();
        Span span = span(delivery);
        Tracer current = tracer.getIfAvailable();
        try (Tracer.SpanInScope _ = current == null || span == null ? null : current.withSpan(span)) {
            AttemptResult result = send(due);
            if (span != null) {
                span.tag(
                        "http.response.status_code",
                        result.statusCode() == null
                                ? "none"
                                : result.statusCode().toString());
                span.tag("ledger.webhooks.outcome", result.outcome());
            }
            deliveries.recordAttempt(due, result);
        } finally {
            if (span != null) {
                span.end();
            }
        }
    }

    /**
     * Sends the attempt through the transport, which connects only outside the network (ADR 170). An attempt that did
     * not reach its destination is recorded alike whatever the reason, a refusal, a wait that ran out or an address
     * inside (ADR 172): the reason goes to this service's log, never to the records the API shows.
     */
    private AttemptResult send(Due due) {
        Delivery delivery = due.delivery();
        Instant started = clock.instant();
        long timestamp = started.getEpochSecond();
        // The secret is kept sealed (ADR 173) and opened here, for this signature only.
        String signature = WebhookSignatures.sign(
                box.open(due.secret(), EndpointRepository.place(delivery.endpointId())),
                delivery.eventId(),
                timestamp,
                delivery.message());
        WebhookTransport.Answer answer;
        try {
            answer = transport.post(
                    URI.create(due.url()),
                    Map.of(
                            WebhookSignatures.EVENT_ID_HEADER,
                            delivery.eventId().toString(),
                            WebhookSignatures.EVENT_TYPE_HEADER,
                            delivery.eventType(),
                            WebhookSignatures.TIMESTAMP_HEADER,
                            Long.toString(timestamp),
                            WebhookSignatures.SIGNATURE_HEADER,
                            signature),
                    delivery.message().getBytes(StandardCharsets.UTF_8));
        } catch (IllegalArgumentException malformed) {
            answer = new WebhookTransport.Answer(null, "the address could not be read");
        }
        Duration took = Duration.between(started, clock.instant());
        if (!answer.reached()) {
            log.info("A webhook attempt did not reach its destination: delivery {}, {}", delivery.id(), answer.cause());
            return new AttemptResult(started, took, null, "connection_error", UNREACHABLE);
        }
        int status = answer.status();
        boolean delivered = status >= 200 && status <= 299;
        return new AttemptResult(
                started,
                took,
                status,
                delivered ? "delivered" : "http_error",
                delivered ? null : "The destination answered " + status);
    }

    /** A client span that continues the event's trace, when the event carried one. */
    private Span span(Delivery delivery) {
        Tracer current = tracer.getIfAvailable();
        Propagator propagation = propagator.getIfAvailable();
        if (current == null || propagation == null) {
            return null;
        }
        Span.Builder builder = delivery.traceparent() == null
                ? current.spanBuilder()
                : propagation.extract(
                        Map.of("traceparent", delivery.traceparent()), (carrier, key) -> carrier.get(key));
        return builder.name("deliver webhook")
                .kind(Span.Kind.CLIENT)
                .tag("ledger.webhooks.event.type", delivery.eventType())
                .tag("ledger.webhooks.delivery.id", delivery.id().toString())
                .start();
    }
}
