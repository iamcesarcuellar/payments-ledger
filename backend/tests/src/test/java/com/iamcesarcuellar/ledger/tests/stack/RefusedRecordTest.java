package com.iamcesarcuellar.ledger.tests.stack;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Await;
import com.iamcesarcuellar.ledger.testing.Stack;
import com.iamcesarcuellar.ledger.testing.StackScenario;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.AlterConfigOp;
import org.apache.kafka.clients.admin.ConfigEntry;
import org.apache.kafka.common.config.ConfigResource;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A record the broker refuses for good, with the real producer and broker (ADR 137): the stack's broker takes records of
 * up to 256 KB and the relay's producer sends up to 1 MB, so an event of 300 KB leaves the relay and is refused by the
 * broker. Its lane stops at it; no event after it in the lane is marked published before it; once the topic takes larger
 * records and the stop is cleared, the lane goes on from it, in order. What the broker did with the event of the same key
 * written after the refused one, before the refusal came back, is printed and kept in the run's output. It stops a lane of
 * the outbox, so make test-stack runs it last.
 */
@Tag("stack-last")
class RefusedRecordTest {

    @Test
    void aRecordTheBrokerRefusesStopsItsLaneUntilTheCauseIsFixed() throws Exception {
        TestOrg organization = TestOrg.create();
        Api owner = organization.owner();
        organization.fund(organization.wallet("customer"), 10_000);
        Stack.awaitQuiet(StackScenario.WAIT);
        UUID refused = Ids.newId(Instant.now());
        String message = Api.JSON.writeValueAsString(Map.of(
                "id",
                refused.toString(),
                "type",
                "seal.created",
                "schemaVersion",
                1,
                "occurredAt",
                Instant.now().toString(),
                "organizationId",
                organization.id.toString(),
                "key",
                organization.id.toString(),
                "data",
                Map.of("padding", "x".repeat(300_000))));
        Stack.jdbc()
                .sql("""
                        INSERT INTO common.outbox (event_id, topic, event_type, schema_version, organization_id, event_key,
                                                   occurred_at, message)
                        VALUES (:id, 'ledger.seals.v1', 'seal.created', 1, :org, :org, now(), :message)""")
                .param("id", refused)
                .param("org", organization.id)
                .param("message", message)
                .update();
        int lane = Stack.jdbc()
                .sql("SELECT lane FROM common.outbox WHERE event_id = :id")
                .param("id", refused)
                .query(Integer.class)
                .single();
        long position = Stack.jdbc()
                .sql("SELECT position FROM common.outbox WHERE event_id = :id")
                .param("id", refused)
                .query(Long.class)
                .single();
        // A fact of the same key after the refused event: a new entry, sealed. The worker's own sealing may seal it
        // before this request does (and may have sealed the first entry before the refused event was written); either
        // way the seal of the new entry has its event after the refused one, in its lane.
        organization.fund(organization.wallet("customer"), 10_000);
        owner.post("/api/v1/seals", null).expect(200);
        String later = Stack.jdbc()
                .sql("""
                        SELECT event_id::text FROM common.outbox WHERE organization_id = :org AND event_type = 'seal.created'
                        AND position > :position ORDER BY position LIMIT 1""")
                .param("org", organization.id)
                .param("position", position)
                .query(String.class)
                .single();

        Await.until(
                "the lane stopped at the refused event",
                StackScenario.WAIT,
                () -> refused.equals(Stack.jdbc()
                        .sql("SELECT stopped_by_event FROM common.outbox_lanes WHERE lane = :lane")
                        .param("lane", lane)
                        .query(UUID.class)
                        .optional()
                        .orElse(null)));
        assertThat(Stack.jdbc()
                        .sql("""
                                SELECT count(*) FROM common.outbox
                                WHERE lane = :lane AND event_key = :key AND position > :position AND published_at IS NOT NULL""")
                        .param("lane", lane)
                        .param("key", organization.id)
                        .param("position", position)
                        .query(Long.class)
                        .single())
                .as("events of its key after the refused one, in its lane, marked published before it")
                .isZero();
        boolean aheadWhileStopped = idsOfKey(organization.id).contains(later);
        System.out.println("refused record: while its lane was stopped, the later event of its key "
                + (aheadWhileStopped ? "was" : "was not") + " in the topic already");

        Map<String, Object> config = Map.of(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG, "kafka:9092");
        try (Admin admin = Admin.create(config)) {
            ConfigResource topic = new ConfigResource(ConfigResource.Type.TOPIC, "ledger.seals.v1");
            Collection<AlterConfigOp> larger = List.of(
                    new AlterConfigOp(new ConfigEntry("max.message.bytes", "1048588"), AlterConfigOp.OpType.SET));
            admin.incrementalAlterConfigs(Map.of(topic, larger)).all().get(30, TimeUnit.SECONDS);
        }
        Stack.jdbc().sql("""
                        UPDATE common.outbox_lanes SET stopped_at = NULL, stopped_by_event = NULL, stopped_reason = NULL
                        WHERE lane = :lane""").param("lane", lane).update();
        Await.until(
                "the lane gone on: nothing left to publish",
                StackScenario.WAIT,
                () -> Stack.jdbc()
                                .sql("SELECT count(*) FROM common.outbox WHERE published_at IS NULL")
                                .query(Long.class)
                                .single()
                        == 0);
        List<String> order = new ArrayList<>(idsOfKey(organization.id));
        assertThat(order).as("both events in the topic").contains(refused.toString(), later);
        System.out.println("refused record: the first appearances of its key in the topic, in order: " + order
                + " (refused " + refused + ", later " + later + ")");
    }

    private static Set<String> idsOfKey(UUID key) {
        Set<String> ids = new LinkedHashSet<>();
        for (Stack.TopicRecord record : Stack.topic("ledger.seals.v1")) {
            if (key.toString().equals(record.key())) {
                ids.add(record.headers().getOrDefault("event-id", ""));
            }
        }
        return ids;
    }
}
