package com.iamcesarcuellar.ledger.api.events;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.common.events.OutboxStore;
import com.iamcesarcuellar.ledger.testing.Await;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestEvents;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.tracing.Tracer;
import io.micrometer.tracing.propagation.Propagator;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * An event whose transaction commits after a later event of its lane was already sent goes out once, and the relay
 * counts it once, as published: never as a copy sent again (ADR 292). Before, the relay kept the last position it had
 * sent of each lane and counted every unpublished event at or below it as a copy, so such an event counted as one in
 * {@code ledger.events.outbox.republished} although it had never been sent. The test plays the later event by raising
 * that old mark of every lane, as a relay that had sent it would have, before the event is written.
 */
@Tag("edge-cases")
class RelayCountsTest {

    @Test
    void anEventThatCommittedAfterALaterOneWasSentIsCountedOnceAndNeverAsACopy() throws Exception {
        TestOrg organization = TestOrg.create();
        TestOrg.Wallet wallet = organization.wallet("customer");
        UUID bank = organization.account("payout_bank");
        TestEvents.publish();
        JdbcClient jdbc = TestApplication.jdbc();
        List<Map<String, Object>> marks = jdbc.sql("SELECT lane, last_position, sent_at FROM common.outbox_sent")
                .query()
                .listOfRows();
        long above = jdbc.sql("SELECT coalesce(max(position), 0) + 1000000 FROM common.outbox")
                .query(Long.class)
                .single();
        jdbc.sql("""
                        INSERT INTO common.outbox_sent (lane, last_position, sent_at)
                        SELECT lane, :above, now() FROM generate_series(0, 7) AS lane
                        ON CONFLICT (lane) DO UPDATE SET last_position = EXCLUDED.last_position""").param("above", above).update();
        SimpleMeterRegistry meters = new SimpleMeterRegistry();
        OutboxRelay relay = null;
        try {
            organization
                    .api()
                    .post(
                            "/api/v1/entries",
                            TestOrg.entryBody("Committed after a later event went out", bank, wallet.accountId(), 700),
                            Keys.fresh())
                    .expect(201);
            long written = jdbc.sql("""
                            SELECT count(*) FROM common.outbox
                            WHERE organization_id = :org AND published_at IS NULL""")
                    .param("org", organization.id)
                    .query(Long.class)
                    .single();
            assertThat(written).as("the entry's events, waiting").isPositive();
            relay = new OutboxRelay(
                    TestApplication.bean(OutboxStore.class),
                    new RelaySettings(
                            "unused:9092",
                            1,
                            25,
                            Duration.ofMillis(20),
                            Duration.ofSeconds(5),
                            Duration.ofSeconds(1),
                            Duration.ofSeconds(60),
                            Duration.ofSeconds(1),
                            Duration.ofSeconds(5),
                            (short) 1,
                            1,
                            null),
                    () -> new RelayLaneStopTest.RefusingPublisher(
                            UUID.randomUUID(), true, new ConcurrentHashMap<>(), null),
                    topics -> {},
                    TestApplication.bean(PlatformTransactionManager.class),
                    jdbc,
                    TestApplication.context().getBeanProvider(Tracer.class),
                    TestApplication.context().getBeanProvider(Propagator.class),
                    meters,
                    Clock.systemUTC());
            relay.start();
            Await.until(
                    "the entry's events published",
                    Duration.ofSeconds(30),
                    () -> jdbc.sql("""
                                    SELECT count(*) = 0 FROM common.outbox
                                    WHERE organization_id = :org AND published_at IS NULL""")
                            .param("org", organization.id)
                            .query(Boolean.class)
                            .single());
            relay.stop();
            relay = null;
            assertThat(total(meters, "ledger.events.outbox.published"))
                    .as("events counted as published")
                    .isGreaterThanOrEqualTo((double) written);
            assertThat(total(meters, "ledger.events.outbox.republished"))
                    .as("events counted as copies sent again")
                    .isZero();
        } finally {
            if (relay != null) {
                relay.stop();
            }
            jdbc.sql("UPDATE common.outbox_sent SET last_position = 0").update();
            for (Map<String, Object> mark : marks) {
                jdbc.sql("UPDATE common.outbox_sent SET last_position = :last, sent_at = :at WHERE lane = :lane")
                        .param("lane", mark.get("lane"))
                        .param("last", mark.get("last_position"))
                        .param("at", mark.get("sent_at"))
                        .update();
            }
            TestEvents.publish();
        }
    }

    private static double total(SimpleMeterRegistry meters, String name) {
        return meters.find(name).counters().stream().mapToDouble(Counter::count).sum();
    }
}
