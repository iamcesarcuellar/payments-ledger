package com.iamcesarcuellar.ledger.ledger.projection;

import com.iamcesarcuellar.ledger.common.events.ConsumedEvent;
import com.iamcesarcuellar.ledger.common.events.EventCatalog;
import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.ledger.events.MovementRecorded;
import com.iamcesarcuellar.ledger.ledger.projection.MovementRepository.Fingerprint;
import com.iamcesarcuellar.ledger.ledger.projection.MovementRepository.Missing;
import com.iamcesarcuellar.ledger.ledger.projection.MovementRepository.State;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * The movements projection as its consumer writes it (ADR 79): every movement of every account, read from the movements
 * topic. What it holds is a function of the set of events it has received, not of the order they came in: a movement is
 * keyed by its entry and line, and nothing is computed when it is written; balances are added up when they are read.
 * So an event that arrives twice, late or out of order leaves the projection as if each had arrived once, in order.
 *
 * <p>Rebuilding deletes every movement and reads the topic again from its start (ADR 78). The consumer of the worker
 * does it; this class keeps the state that tells readers the projection is rebuilding, and its fingerprint.
 */
@Component
public class MovementProjection {

    /** The consumer that keeps the projection, and the name of its group and its inbox. */
    public static final String CONSUMER = "movements-projection";

    private final MovementRepository movements;
    private final JsonMapper mapper;
    private final MeterRegistry meters;
    private final Clock clock;
    private final AtomicBoolean gauges = new AtomicBoolean();
    private final AtomicLong missingLines = new AtomicLong();
    private final AtomicReference<Instant> oldestMissing = new AtomicReference<>();

    public MovementProjection(MovementRepository movements, JsonMapper mapper, MeterRegistry meters, Clock clock) {
        this.movements = movements;
        this.mapper = mapper;
        this.meters = meters;
        this.clock = clock;
    }

    /** Whether the projection is built from events of this type. */
    public boolean takes(String type) {
        return EventCatalog.MOVEMENT_RECORDED.name().equals(type);
    }

    /**
     * Applies a {@code movement.recorded} event in the caller's transaction, which also marks it in the inbox; true when
     * it wrote the movement. A version this code does not know is refused, so that the event waits in the retry topics
     * and the failed topic until code that knows it runs.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean apply(ConsumedEvent event) {
        if (event.schemaVersion() != EventCatalog.MOVEMENT_RECORDED.version()) {
            throw new IllegalStateException(
                    "movement.recorded version " + event.schemaVersion() + " is not known here");
        }
        MovementRecorded movement = event.data(mapper, MovementRecorded.class);
        if (movement.entryId() == null
                || movement.accountId() == null
                || movement.side() == null
                || movement.currency() == null
                || movement.entryKind() == null
                || movement.recordedAt() == null) {
            throw new IllegalArgumentException("Event " + event.id() + " is not a whole movement");
        }
        return movements.insert(event.organizationId(), event.id(), movement);
    }

    /**
     * Starts a rebuild in the caller's transaction: every movement is deleted and the projection reads as rebuilding
     * until the consumer reaches {@code targets}, the end offsets the topic had when the consumer went back to its start.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public int startRebuild(String targets) {
        movements.lockState();
        int deleted = movements.startRebuild(targets, clock.instant());
        rebuilds("started");
        return deleted;
    }

    /** Ends the rebuild once the consumer has read up to its targets: the projection is ready again. */
    @Transactional
    public void finishRebuild() {
        if (movements.lockState().rebuilding()) {
            movements.finishRebuild(clock.instant());
            rebuilds("finished");
        }
    }

    @Transactional(readOnly = true)
    public State state() {
        return movements.state();
    }

    /** The fingerprint of the movements of entries recorded before {@code before}, or of all of them when it is null. */
    @Transactional(readOnly = true)
    public Fingerprint fingerprint(Instant before) {
        return movements.fingerprint(before == null ? null : Ids.lowestAt(before));
    }

    /**
     * Measures, over the whole ledger, what the projection does not show yet, and keeps it in the gauges
     * {@code ledger.projection.movements.missing} and {@code ledger.projection.movements.behind} (seconds since the
     * oldest line missing; zero when nothing is). The worker calls it every few seconds.
     */
    @Transactional(readOnly = true)
    public Missing measure() {
        Missing missing = movements.missing();
        if (gauges.compareAndSet(false, true)) {
            Gauge.builder("ledger.projection.movements.missing", missingLines, AtomicLong::get)
                    .description("Ledger lines the movements projection does not show yet")
                    .register(meters);
            Gauge.builder("ledger.projection.movements.behind", this, MovementProjection::behindSeconds)
                    .description("How long ago the oldest ledger line the projection does not show yet was recorded; "
                            + "zero when it shows every line")
                    .baseUnit("seconds")
                    .register(meters);
        }
        missingLines.set(missing.lines());
        oldestMissing.set(missing.oldest());
        return missing;
    }

    private double behindSeconds() {
        Instant oldest = oldestMissing.get();
        return oldest == null
                ? 0
                : Math.max(0, Duration.between(oldest, clock.instant()).toMillis() / 1000.0);
    }

    private void rebuilds(String outcome) {
        Counter.builder("ledger.projection.movements.rebuilds")
                .description("Rebuilds of the movements projection from the start of its topic, started and finished")
                .tag("outcome", outcome)
                .register(meters)
                .increment();
    }
}
