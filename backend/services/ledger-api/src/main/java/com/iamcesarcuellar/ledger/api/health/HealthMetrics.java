package com.iamcesarcuellar.ledger.api.health;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.MultiGauge;
import io.micrometer.core.instrument.Tags;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * The states of the system's health as a gauge, {@code ledger.health.state}, by part (outbox, consumer, projection, job)
 * and name: 0 ok, 1 attention, 2 bad. They are taken from {@link SystemHealth}, the computation the panel's health screen
 * reads, so that the dashboards and the panel never disagree (ADR 218). Measured on a thread of its own, every interval,
 * only while telemetry is exported: with it off, nothing reads them (ADR 210).
 */
@Component
@ConditionalOnProperty(name = "ledger.telemetry.export-enabled", havingValue = "true")
class HealthMetrics implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(HealthMetrics.class);
    private static final Map<String, Integer> VALUES = Map.of("ok", 0, "attention", 1, "bad", 2);

    private final SystemHealth system;
    private final Clock clock;
    private final MultiGauge states;
    private final Duration initialDelay;
    private final Duration interval;
    private volatile ScheduledExecutorService executor;
    private volatile ScheduledFuture<?> measuring;

    HealthMetrics(
            SystemHealth system,
            Clock clock,
            MeterRegistry meters,
            @Value("${ledger.health.metrics.initial-delay:PT5S}") Duration initialDelay,
            @Value("${ledger.health.metrics.interval:PT15S}") Duration interval) {
        this.system = system;
        this.clock = clock;
        this.initialDelay = initialDelay;
        this.interval = interval;
        this.states = MultiGauge.builder("ledger.health.state")
                .description("The state of each part of the system's health, as the panel shows it: 0 ok, 1 attention, "
                        + "2 bad")
                .register(meters);
    }

    @Override
    public void start() {
        ScheduledExecutorService started = Executors.newSingleThreadScheduledExecutor(
                Thread.ofPlatform().name("health-metrics").daemon(true).factory());
        measuring = started.scheduleWithFixedDelay(
                this::measure, initialDelay.toMillis(), interval.toMillis(), TimeUnit.MILLISECONDS);
        executor = started;
    }

    @Override
    public void stop() {
        ScheduledFuture<?> scheduled = measuring;
        ScheduledExecutorService running = executor;
        measuring = null;
        executor = null;
        if (scheduled != null) {
            scheduled.cancel(false);
        }
        if (running != null) {
            running.shutdownNow();
        }
    }

    @Override
    public boolean isRunning() {
        return executor != null;
    }

    void measure() {
        try {
            SystemHealth.Parts parts = system.measure(clock.instant());
            List<MultiGauge.Row<?>> rows = new ArrayList<>();
            rows.add(row("outbox", "outbox", parts.outbox().state()));
            parts.consumers().forEach(consumer -> rows.add(row("consumer", consumer.consumer(), consumer.state())));
            parts.projections()
                    .forEach(projection -> rows.add(row("projection", projection.name(), projection.state())));
            parts.jobs().forEach(job -> rows.add(row("job", job.job(), job.state())));
            states.register(rows, true);
        } catch (RuntimeException failed) {
            log.warn("The system's health could not be measured for its gauges: {}", failed.toString());
        }
    }

    private static MultiGauge.Row<Number> row(String part, String name, String state) {
        return MultiGauge.Row.of(Tags.of("part", part, "name", name), VALUES.getOrDefault(state, 2));
    }
}
