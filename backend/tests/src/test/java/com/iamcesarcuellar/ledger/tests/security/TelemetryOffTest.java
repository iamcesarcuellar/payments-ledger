package com.iamcesarcuellar.ledger.tests.security;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.composite.CompositeMeterRegistry;
import io.micrometer.registry.otlp.OtlpMeterRegistry;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.sdk.logs.export.LogRecordExporter;
import io.opentelemetry.sdk.trace.export.SpanExporter;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.context.ConfigurableApplicationContext;

/**
 * With the observability off (ADR 210), as the tests' application runs, the product exports nothing and spends nothing on
 * it: no exporter of metrics, spans or logs exists; no registry records a measure, so every meter is a no-op; no span is
 * recorded, while the trace context still exists for the logs and the outbox to carry; the log appender that would hand
 * records to OpenTelemetry is off the root logger; and the measure of the system's health for its metrics never runs.
 */
@Tag("security")
class TelemetryOffTest {

    @Test
    void withTheObservabilityOffNothingIsExportedAndNothingIsSpentOnIt() {
        ConfigurableApplicationContext context = TestApplication.context();

        assertThat(context.getBeanNamesForType(OtlpMeterRegistry.class))
                .as("an exporter of metrics")
                .isEmpty();
        assertThat(context.getBeanNamesForType(SpanExporter.class))
                .as("an exporter of spans")
                .isEmpty();
        assertThat(context.getBeanNamesForType(LogRecordExporter.class))
                .as("an exporter of logs")
                .isEmpty();
        assertThat(context.containsBean("healthMetrics"))
                .as("the measure of health for its gauges")
                .isFalse();

        MeterRegistry meters = context.getBean(MeterRegistry.class);
        assertThat(meters).isInstanceOf(CompositeMeterRegistry.class);
        assertThat(((CompositeMeterRegistry) meters).getRegistries())
                .as("the registries that record")
                .isEmpty();
        Counter counter = Counter.builder("ledger.tests.telemetry.off").register(meters);
        counter.increment(1_000);
        assertThat(counter.count()).as("what a meter keeps").isZero();

        Span span = context.getBean(OpenTelemetry.class)
                .getTracer("ledger-tests")
                .spanBuilder("telemetry off")
                .startSpan();
        try {
            assertThat(span.isRecording()).as("whether a span is recorded").isFalse();
            assertThat(span.getSpanContext().isValid())
                    .as("the trace context, which the logs and the outbox still carry")
                    .isTrue();
        } finally {
            span.end();
        }

        Logger root = ((LoggerContext) LoggerFactory.getILoggerFactory()).getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        assertThat(root.getAppender("OPENTELEMETRY"))
                .as("the appender of logs to OpenTelemetry")
                .isNull();
        assertThat(root.getAppender("CONSOLE")).as("the console's appender").isNotNull();
    }
}
