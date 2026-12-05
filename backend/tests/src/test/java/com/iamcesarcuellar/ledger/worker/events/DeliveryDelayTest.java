package com.iamcesarcuellar.ledger.worker.events;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.common.events.ConsumedEvent;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

/**
 * The delay of delivery (ADR 209): from an event's recording to its effect in a consumer, by consumer, in the buckets the
 * objective of delivery is measured with (thirty seconds is one of them); an event with no recording time, or one from a
 * clock ahead of the consumer's, counts as no delay rather than a negative one.
 */
@Tag("unit")
class DeliveryDelayTest {

    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final EventProcessor processor = new EventProcessor(
            null,
            null,
            null,
            new Drills(false),
            new StaticListableBeanFactory().getBeanProvider(Tracer.class),
            new StaticListableBeanFactory().getBeanProvider(Propagator.class),
            meters);
    private final ConsumerDefinition projection = new ConsumerDefinition(
            "movements-projection",
            List.of("ledger.movements.v1"),
            new ConsumerDefinition.Handler() {
                @Override
                public boolean takes(String type) {
                    return true;
                }

                @Override
                public void apply(ConsumedEvent event) {}
            },
            null);

    @Test
    void theDelayOfEachEventIsMeasuredByConsumerInTheObjectivesBuckets() {
        Instant now = Instant.parse("2026-12-04T15:00:00Z");
        processor.delivered(projection, now.minusMillis(400), now);
        processor.delivered(projection, now.minusSeconds(12), now);
        processor.delivered(projection, now.minusSeconds(45), now);
        processor.delivered(projection, now.plusSeconds(2), now);
        processor.delivered(projection, null, now);

        Timer delay = meters.get("ledger.events.delivery.delay")
                .tag("consumer", "movements-projection")
                .timer();
        assertThat(delay.count())
                .as("events measured; the one with no recording time is not")
                .isEqualTo(4);
        assertThat(delay.max(java.util.concurrent.TimeUnit.SECONDS)).isEqualTo(45.0);
        Map<Double, Double> buckets = new TreeMap<>();
        Arrays.stream(delay.takeSnapshot().histogramCounts())
                .forEach(bucket -> buckets.put(bucket.bucket(java.util.concurrent.TimeUnit.SECONDS), bucket.count()));
        assertThat(buckets.keySet()).containsExactlyElementsOf(EventProcessor.DELAY_BUCKETS);
        assertThat(buckets.get(1.0))
                .as("within a second: one ahead of the clock, and 400 ms")
                .isEqualTo(2.0);
        assertThat(buckets.get(10.0)).isEqualTo(2.0);
        assertThat(buckets.get(30.0))
                .as("within the objective's thirty seconds")
                .isEqualTo(3.0);
        assertThat(buckets.get(60.0)).isEqualTo(4.0);
        assertThat(buckets.get(300.0)).isEqualTo(4.0);
    }
}
