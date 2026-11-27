package com.iamcesarcuellar.ledger.common.events;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.TraceContext;
import io.micrometer.tracing.Tracer;
import java.util.regex.Pattern;
import org.springframework.beans.factory.ObjectProvider;

/**
 * The W3C trace context ({@code traceparent}) of the span that is current when an event is written, so that the relay
 * and the consumers continue the trace of whoever produced it (ADR 70): one operation is followed from the HTTP request
 * to the consumer's effect, through the database, the outbox and Kafka.
 */
public class Traceparents {

    private static final Pattern FORMAT = Pattern.compile("[0-9a-f]{2}-[0-9a-f]{32}-[0-9a-f]{16}-[0-9a-f]{2}");

    private final ObjectProvider<Tracer> tracer;

    public Traceparents(ObjectProvider<Tracer> tracer) {
        this.tracer = tracer;
    }

    /** The current span's trace context, or null when nothing is being traced. */
    public String current() {
        Tracer current = tracer.getIfAvailable();
        if (current == null) {
            return null;
        }
        Span span = current.currentSpan();
        if (span == null) {
            return null;
        }
        TraceContext context = span.context();
        String value = "00-" + context.traceId() + "-" + context.spanId() + "-"
                + (Boolean.TRUE.equals(context.sampled()) ? "01" : "00");
        return FORMAT.matcher(value).matches() ? value : null;
    }

    /** Whether a header value is a trace context of the shape the outbox keeps. */
    public static boolean valid(String traceparent) {
        return traceparent != null && FORMAT.matcher(traceparent).matches();
    }
}
