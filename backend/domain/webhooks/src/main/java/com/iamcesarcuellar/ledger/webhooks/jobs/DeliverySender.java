package com.iamcesarcuellar.ledger.webhooks.jobs;

import com.iamcesarcuellar.ledger.common.jobs.JobRuns;
import com.iamcesarcuellar.ledger.webhooks.internal.Delivery;
import com.iamcesarcuellar.ledger.webhooks.internal.DeliveryRepository.Due;
import com.iamcesarcuellar.ledger.webhooks.internal.DeliveryService;
import com.iamcesarcuellar.ledger.webhooks.internal.DeliveryService.AttemptResult;
import com.iamcesarcuellar.ledger.webhooks.internal.WebhookSignatures;
import com.iamcesarcuellar.ledger.webhooks.internal.WebhooksProperties;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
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

    private final DeliveryService deliveries;
    private final JobRuns runs;
    private final WebhooksProperties properties;
    private final ObjectProvider<Tracer> tracer;
    private final ObjectProvider<Propagator> propagator;
    private final Clock clock;
    private final HttpClient http;

    DeliverySender(
            DeliveryService deliveries,
            WebhooksProperties properties,
            ObjectProvider<Tracer> tracer,
            ObjectProvider<Propagator> propagator,
            Clock clock,
            JobRuns runs) {
        this.runs = runs;
        this.deliveries = deliveries;
        this.properties = properties;
        this.tracer = tracer;
        this.propagator = propagator;
        this.clock = clock;
        this.http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(properties.timeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .executor(Executors.newVirtualThreadPerTaskExecutor())
                .build();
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
        try (Tracer.SpanInScope scope = current == null || span == null ? null : current.withSpan(span)) {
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

    private AttemptResult send(Due due) {
        Delivery delivery = due.delivery();
        Instant started = clock.instant();
        long timestamp = started.getEpochSecond();
        String signature = WebhookSignatures.sign(due.secret(), delivery.eventId(), timestamp, delivery.message());
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(due.url()))
                    .timeout(properties.timeout())
                    .header("Content-Type", "application/json")
                    .header("User-Agent", "payments-ledger-webhooks/1")
                    .header(
                            WebhookSignatures.EVENT_ID_HEADER,
                            delivery.eventId().toString())
                    .header(WebhookSignatures.EVENT_TYPE_HEADER, delivery.eventType())
                    .header(WebhookSignatures.TIMESTAMP_HEADER, Long.toString(timestamp))
                    .header(WebhookSignatures.SIGNATURE_HEADER, signature)
                    .POST(HttpRequest.BodyPublishers.ofString(delivery.message(), StandardCharsets.UTF_8))
                    .build();
            HttpResponse<Void> response = http.send(request, HttpResponse.BodyHandlers.discarding());
            Duration took = Duration.between(started, clock.instant());
            int status = response.statusCode();
            boolean delivered = status >= 200 && status <= 299;
            return new AttemptResult(
                    started,
                    took,
                    status,
                    delivered ? "delivered" : "http_error",
                    delivered ? null : "The destination answered " + status);
        } catch (HttpTimeoutException late) {
            return new AttemptResult(
                    started,
                    Duration.between(started, clock.instant()),
                    null,
                    "timeout",
                    "No answer within " + properties.timeout().toMillis() + " ms");
        } catch (IOException | IllegalArgumentException unreachable) {
            return new AttemptResult(
                    started,
                    Duration.between(started, clock.instant()),
                    null,
                    "connection_error",
                    unreachable.getClass().getSimpleName() + ": " + unreachable.getMessage());
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return new AttemptResult(
                    started, Duration.between(started, clock.instant()), null, "connection_error", "Interrupted");
        }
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
