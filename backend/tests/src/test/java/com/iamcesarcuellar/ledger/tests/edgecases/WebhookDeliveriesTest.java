package com.iamcesarcuellar.ledger.tests.edgecases;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Await;
import com.iamcesarcuellar.ledger.testing.Jobs;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.Scenario;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestEvents;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import com.iamcesarcuellar.ledger.testing.WebhookReceiver;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * How deliveries of webhooks end in the cases whose behaviour is settled here: a destination that was paused or
 * disabled when an event happened never gets it; a resend asked for while an attempt is out, even the last one, comes
 * after it; a delivery delivered and then resent without success ends failed; and an attempt that was out when its
 * destination was disabled is kept in the delivery's record.
 */
@Tag("edge-cases")
class WebhookDeliveriesTest {

    /** What happened while a destination was paused, or disabled, is never delivered to it, not even once it is active. */
    @Test
    void aDestinationGetsNothingOfWhatHappenedWhileItWasPausedOrDisabled() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String key = Scenario.mobileKey(api, organization.wallet("customer"));
        WebhookReceiver receiver = WebhookReceiver.start();
        try {
            UUID webhook = destination(api, receiver);
            String path = "/api/v1/webhooks/" + webhook;
            api.post(path + "/pause", null).expect(200);
            Scenario.pay(api, key, 61_000);
            TestEvents.publish();
            api.post(path + "/resume", null).expect(200);
            Jobs.sendWebhooks();
            api.post(path + "/disable", null).expect(200);
            Scenario.pay(api, key, 62_000);
            TestEvents.publish();
            api.post(path + "/resume", null).expect(200);
            Jobs.sendWebhooks();
            assertThat(deliveries(api, webhook)).isEmpty();
            assertThat(receiver.received()).isEmpty();

            UUID afterwards = Scenario.pay(api, key, 63_000);
            TestEvents.publish();
            Jobs.sendWebhooks();
            assertThat(deliveries(api, webhook)).hasSize(1);
            assertThat(receiver.received())
                    .singleElement()
                    .satisfies(received -> assertThat(received.body()).contains(afterwards.toString()));
        } finally {
            receiver.stop();
        }
    }

    /**
     * A resend asked for while the last automatic attempt is out is made after that attempt, by hand, instead of being
     * lost when that attempt fails and ends the delivery.
     */
    @Test
    void aResendAskedForWhileTheLastAttemptIsOutIsMadeAfterIt() throws Exception {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String key = Scenario.mobileKey(api, organization.wallet("customer"));
        WebhookReceiver receiver = WebhookReceiver.start();
        try {
            UUID webhook = destination(api, receiver);
            Scenario.pay(api, key, 64_000);
            TestEvents.publish();
            receiver.failNext(4);
            for (int attempt = 1; attempt <= 4; attempt++) {
                Jobs.sendWebhooks();
                TestApplication.CLOCK.advance(Duration.ofMinutes(2));
            }
            JsonNode waiting = deliveries(api, webhook).getFirst();
            assertThat(waiting.path("attemptCount").asInt()).isEqualTo(4);
            assertThat(waiting.path("status").asString(null)).isEqualTo("pending");
            String delivery = waiting.path("id").asString();
            String path = "/api/v1/webhooks/" + webhook + "/deliveries/" + delivery;

            receiver.holdNext(1);
            receiver.failNext(1);
            CompletableFuture<Void> last = CompletableFuture.runAsync(Jobs::sendWebhooks);
            Await.until(
                    "the fifth attempt reaching the destination",
                    Duration.ofSeconds(30),
                    () -> receiver.received().size() == 5);
            api.post(path + "/resend", null, Keys.fresh()).expect(202);
            receiver.release();
            last.get(1, TimeUnit.MINUTES);

            Api.Reply afterLast = api.get(path).expect(200);
            assertThat(afterLast.string("/delivery/status"))
                    .as("the resend still waits")
                    .isEqualTo("pending");
            assertThat(afterLast.at("/attempts").size()).isEqualTo(5);
            Jobs.sendWebhooks();
            Api.Reply resent = api.get(path).expect(200);
            assertThat(resent.string("/delivery/status")).isEqualTo("delivered");
            JsonNode attempts = resent.at("/attempts");
            assertThat(attempts.size()).isEqualTo(6);
            assertThat(attempts.get(4).path("manual").asBoolean())
                    .as("the last automatic attempt")
                    .isFalse();
            assertThat(attempts.get(5).path("manual").asBoolean())
                    .as("the resend")
                    .isTrue();
            assertThat(attempts.get(5).path("outcome").asString(null)).isEqualTo("delivered");
            assertThat(receiver.received()).hasSize(6);
        } finally {
            receiver.stop();
        }
    }

    /** A resend by hand is one attempt, and the delivery ends as it says: a delivered delivery resent in vain is failed. */
    @Test
    void aDeliveredDeliveryResentWithoutSuccessEndsFailed() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String key = Scenario.mobileKey(api, organization.wallet("customer"));
        WebhookReceiver receiver = WebhookReceiver.start();
        try {
            UUID webhook = destination(api, receiver);
            Scenario.pay(api, key, 65_000);
            TestEvents.publish();
            Jobs.sendWebhooks();
            JsonNode delivered = deliveries(api, webhook).getFirst();
            assertThat(delivered.path("status").asString(null)).isEqualTo("delivered");
            String path = "/api/v1/webhooks/" + webhook + "/deliveries/"
                    + delivered.path("id").asString();
            receiver.failNext(1);
            api.post(path + "/resend", null, Keys.fresh()).expect(202);
            Jobs.sendWebhooks();
            Api.Reply after = api.get(path).expect(200);
            assertThat(after.string("/delivery/status")).isEqualTo("failed");
            assertThat(after.at("/attempts").size()).isEqualTo(2);
            assertThat(after.at("/attempts").get(1).path("manual").asBoolean()).isTrue();
        } finally {
            receiver.stop();
        }
    }

    /** An attempt that was out when its destination was disabled, and failed, is recorded; its delivery stays failed. */
    @Test
    void aFailedAttemptOutWhenItsDestinationIsDisabledIsKeptAndTheDeliveryStaysFailed() throws Exception {
        assertThat(attemptOutWhileDisabled(true)).isEqualTo("failed");
    }

    /** An attempt that was out when its destination was disabled, and delivered, is recorded; its delivery is delivered. */
    @Test
    void aDeliveringAttemptOutWhenItsDestinationIsDisabledIsKeptAndTheDeliveryIsDelivered() throws Exception {
        assertThat(attemptOutWhileDisabled(false)).isEqualTo("delivered");
    }

    /** Disables the destination while its first attempt is out, and answers how the delivery ended. */
    private static String attemptOutWhileDisabled(boolean failing) throws Exception {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String key = Scenario.mobileKey(api, organization.wallet("customer"));
        WebhookReceiver receiver = WebhookReceiver.start();
        try {
            UUID webhook = destination(api, receiver);
            Scenario.pay(api, key, failing ? 66_001 : 66_002);
            TestEvents.publish();
            receiver.holdNext(1);
            if (failing) {
                receiver.failNext(1);
            }
            CompletableFuture<Void> out = CompletableFuture.runAsync(Jobs::sendWebhooks);
            Await.until(
                    "the attempt reaching the destination",
                    Duration.ofSeconds(30),
                    () -> receiver.received().size() == 1);
            api.post("/api/v1/webhooks/" + webhook + "/disable", null).expect(200);
            receiver.release();
            out.get(1, TimeUnit.MINUTES);
            JsonNode delivery = deliveries(api, webhook).getFirst();
            Api.Reply detail = api.get("/api/v1/webhooks/" + webhook + "/deliveries/"
                            + delivery.path("id").asString())
                    .expect(200);
            assertThat(detail.at("/attempts").size())
                    .as("the attempt is in the record")
                    .isEqualTo(1);
            assertThat(detail.at("/attempts").get(0).path("outcome").asString(null))
                    .isEqualTo(failing ? "http_error" : "delivered");
            return delivery.path("status").asString(null);
        } finally {
            receiver.stop();
        }
    }

    private static UUID destination(Api api, WebhookReceiver receiver) {
        return api.post(
                        "/api/v1/webhooks",
                        Map.of(
                                "url",
                                receiver.url(),
                                "description",
                                "A synthetic destination",
                                "eventTypes",
                                List.of("payment.completed")),
                        Keys.fresh())
                .expect(201)
                .id();
    }

    private static List<JsonNode> deliveries(Api api, UUID webhook) {
        JsonNode items = api.get("/api/v1/webhooks/" + webhook + "/deliveries")
                .expect(200)
                .at("/items");
        return java.util.stream.StreamSupport.stream(items.spliterator(), false).toList();
    }
}
