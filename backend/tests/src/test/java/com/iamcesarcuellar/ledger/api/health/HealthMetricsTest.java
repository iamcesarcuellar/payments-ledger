package com.iamcesarcuellar.ledger.api.health;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.common.events.ConsumerLagStore;
import com.iamcesarcuellar.ledger.common.events.ConsumerLagStore.PartitionLag;
import com.iamcesarcuellar.ledger.common.jobs.JobStatusStore;
import com.iamcesarcuellar.ledger.common.jobs.JobStatusStore.JobStatus;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The gauge of the system's health (ADR 218) says what the panel's health screen says, because both read one
 * computation: every part the screen shows (the outbox, each consumer, the projection, each job) is a row of
 * ledger.health.state, labelled by its part and its name, with its state as 0, 1 or 2; and nothing else is. The test
 * records two consumers and two jobs of its own, in different states, and removes them at its end.
 */
@Tag("edge-cases")
class HealthMetricsTest {

    private static final Map<String, Double> VALUES = Map.of("ok", 0.0, "attention", 1.0, "bad", 2.0);

    @Test
    void theGaugeOfHealthSaysWhatThePanelsHealthScreenSays() {
        SystemHealth system = TestApplication.bean(SystemHealth.class);
        Clock clock = TestApplication.bean(Clock.class);
        Instant now = clock.instant();
        TestApplication.bean(ConsumerLagStore.class)
                .record(List.of(
                        new PartitionLag("health-gauge-current", "ledger.movements.v1", 0, 10, 10, now),
                        new PartitionLag("health-gauge-failing", "ledger.movements.v1", 0, 10, 10, now),
                        new PartitionLag(
                                "health-gauge-failing",
                                "ledger.movements.v1.health-gauge-failing.failed",
                                0,
                                0,
                                2,
                                now)));
        JobStatusStore jobs = TestApplication.bean(JobStatusStore.class);
        jobs.record(new JobStatus("health-gauge-current", true, now, null, null, 0, null, Map.of(), now));
        jobs.record(new JobStatus("health-gauge-off", false, null, null, null, 0, null, Map.of(), now));
        try {
            SimpleMeterRegistry meters = new SimpleMeterRegistry();
            HealthMetrics metrics =
                    new HealthMetrics(system, clock, meters, Duration.ofSeconds(5), Duration.ofSeconds(15));

            metrics.measure();
            SystemHealth.Parts parts = system.measure(clock.instant());

            Map<String, Double> screen = new TreeMap<>();
            screen.put("outbox/outbox", VALUES.get(parts.outbox().state()));
            parts.consumers()
                    .forEach(consumer -> screen.put("consumer/" + consumer.consumer(), VALUES.get(consumer.state())));
            parts.projections()
                    .forEach(projection ->
                            screen.put("projection/" + projection.name(), VALUES.get(projection.state())));
            parts.jobs().forEach(job -> screen.put("job/" + job.job(), VALUES.get(job.state())));
            Map<String, Double> gauge = new TreeMap<>();
            for (Gauge row : meters.find("ledger.health.state").gauges()) {
                gauge.put(row.getId().getTag("part") + "/" + row.getId().getTag("name"), row.value());
            }

            assertThat(gauge).as("the gauge's rows, part/name and state").isEqualTo(screen);
            assertThat(gauge)
                    .as("the parts the test recorded, each in its state")
                    .containsEntry("consumer/health-gauge-current", 0.0)
                    .containsEntry("consumer/health-gauge-failing", 2.0)
                    .containsEntry("job/health-gauge-current", 0.0)
                    .containsEntry("job/health-gauge-off", 1.0)
                    .containsKeys("outbox/outbox", "projection/movements");
        } finally {
            TestApplication.jdbc()
                    .sql("DELETE FROM common.consumer_lag WHERE consumer LIKE 'health-gauge-%'")
                    .update();
            TestApplication.jdbc()
                    .sql("DELETE FROM common.job_status WHERE job LIKE 'health-gauge-%'")
                    .update();
        }
    }
}
