package com.iamcesarcuellar.ledger.benchmarks;

import com.iamcesarcuellar.ledger.common.events.ConsumedEvent;
import com.iamcesarcuellar.ledger.common.events.EventCatalog;
import com.iamcesarcuellar.ledger.common.events.Outbox;
import com.iamcesarcuellar.ledger.ledger.events.MovementRecorded;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import org.openjdk.jmh.annotations.Benchmark;
import tools.jackson.databind.json.JsonMapper;

/**
 * The event of one movement: written once for each line of an entry, so twice for a transfer, and read once by each
 * consumer that takes it.
 */
public class EventBenchmark extends CoreBenchmark {

    private final JsonMapper mapper = JsonMapper.builder().build();
    private final UUID organization = UUID.fromString("0198a6d2-5a10-7bbb-8ccc-0123456789ab");
    private final UUID account = UUID.fromString("0198a6d2-5a12-7aaa-8bbb-0123456789ab");
    private final Instant recorded = Instant.parse("2026-12-07T20:30:00.123Z");
    private final Outbox.Envelope event = new Outbox.Envelope(
            UUID.fromString("0198a6d2-5a14-7eee-9fff-0123456789ab"),
            EventCatalog.MOVEMENT_RECORDED.name(),
            1,
            recorded,
            organization,
            account,
            "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01",
            new MovementRecorded(
                    UUID.fromString("0198a6d2-5a15-7fff-8aaa-0123456789ab"),
                    1,
                    2,
                    account,
                    "debit",
                    1_250_000,
                    "COP",
                    "manual",
                    null,
                    null,
                    recorded));
    private final byte[] published = mapper.writeValueAsString(event).getBytes(StandardCharsets.UTF_8);

    @Benchmark
    public String writeAnEvent() {
        return mapper.writeValueAsString(event);
    }

    @Benchmark
    public MovementRecorded readAnEvent() {
        return ConsumedEvent.parse(mapper, published).data(mapper, MovementRecorded.class);
    }
}
