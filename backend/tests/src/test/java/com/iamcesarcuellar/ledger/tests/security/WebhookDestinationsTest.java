package com.iamcesarcuellar.ledger.tests.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Jobs;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.Scenario;
import com.iamcesarcuellar.ledger.testing.TestDatabase;
import com.iamcesarcuellar.ledger.testing.TestEvents;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import com.iamcesarcuellar.ledger.testing.WebhookReceiver;
import com.iamcesarcuellar.ledger.webhooks.internal.DestinationPolicy;
import com.iamcesarcuellar.ledger.webhooks.internal.WebhookTransport;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * Where a webhook may go, and what a failed one tells (ADR 170, 172): a destination never points inside a network, when
 * it is created or when each attempt is sent, on the addresses resolved then; no redirect is followed; an attempt ends
 * within its time and reads no more of the answer than its most; and an attempt that did not reach its destination looks
 * the same whatever the reason. No request of these tests leaves this machine: names are resolved by a resolver of the
 * test, and the only addresses connected to are the loopback's.
 */
@Tag("security")
class WebhookDestinationsTest {

    private static final byte[] BODY = "{}".getBytes(StandardCharsets.UTF_8);

    /** The tests' policy: the loopback address is named, as a local stack names its receivers. */
    private static DestinationPolicy loopback() {
        return new DestinationPolicy(List.of("127.0.0.1"), "test");
    }

    @Test
    void everyKindOfAddressInsideANetworkIsToldApart() {
        List<String> inside = List.of(
                "0.0.0.0",
                "0.1.2.3",
                "10.1.2.3",
                "100.64.0.1",
                "100.127.255.254",
                "127.0.0.1",
                "127.255.255.254",
                "169.254.169.254",
                "172.16.0.1",
                "172.31.255.254",
                "192.0.0.192",
                "192.0.2.10",
                "192.88.99.1",
                "192.168.0.1",
                "198.18.0.1",
                "198.19.255.254",
                "198.51.100.7",
                "203.0.113.9",
                "224.0.0.1",
                "239.255.255.250",
                "240.0.0.1",
                "255.255.255.255",
                "::",
                "::1",
                "::ffff:127.0.0.1",
                "::127.0.0.1",
                "64:ff9b::7f00:1",
                "64:ff9b:1::1",
                "100::1",
                "2001::1",
                "2001:db8::1",
                "2002:7f00:1::",
                "fc00::1",
                "fd00:ec2::254",
                "fe80::1",
                "fec0::1",
                "ff02::1");
        List<String> outside = List.of(
                "11.22.33.44",
                "100.63.255.255",
                "100.128.0.1",
                "172.15.255.254",
                "172.32.0.1",
                "192.0.1.1",
                "192.169.0.1",
                "198.17.255.254",
                "198.20.0.1",
                "223.255.255.254",
                "2606:4700:4700::1111",
                "2a00:1450:4001::1",
                "64:ff9b::b16:212c",
                "2002:b16:212c::");
        inside.forEach(address -> assertThat(DestinationPolicy.inside(InetAddress.ofLiteral(address)))
                .as(address)
                .isTrue());
        outside.forEach(address -> assertThat(DestinationPolicy.inside(InetAddress.ofLiteral(address)))
                .as(address)
                .isFalse());
    }

    @Test
    void aDestinationInsideANetworkIsRefusedWhenItIsCreated() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        List<String> inside = List.of(
                "http://localhost:8080/hook",
                "http://127.0.0.2/hook",
                "http://0.0.0.0/hook",
                "http://10.0.0.5/hook",
                "http://172.16.0.1/hook",
                "http://192.168.1.1/hook",
                "http://100.100.100.200/latest/meta-data",
                "http://169.254.169.254/latest/meta-data/",
                "http://[::1]/hook",
                "http://[fd00:ec2::254]/latest/meta-data/",
                "http://[fe80::1]/hook",
                "http://[::ffff:10.0.0.1]/hook",
                "http://[64:ff9b::a00:1]/hook",
                "http://[2002:a00:1::]/hook");
        for (String url : inside) {
            Api.Reply refused = api.post("/api/v1/webhooks", destination(url), Keys.fresh());
            assertThat(refused.status()).as(url + " → " + refused.text()).isEqualTo(422);
            assertThat(refused.problem()).as(url).isEqualTo("webhook-url-not-allowed");
        }
        assertThat(api.get("/api/v1/webhooks").expect(200).at("/items").size())
                .as("nothing was created")
                .isZero();
        // A public address is taken; this one is disabled at once, so that nothing is ever sent to it.
        UUID taken = api.post("/api/v1/webhooks", destination("https://11.22.33.44/hook"), Keys.fresh())
                .expect(201)
                .id();
        api.post("/api/v1/webhooks/" + taken + "/disable", null).expect(200);
    }

    /**
     * A name that resolved outside when the destination was created, and resolves inside when an attempt is sent, is not
     * reached: the attempt connects only to the addresses the policy checked then. Named, the same name is reached,
     * through the same resolver: the connection follows what the policy resolved, and nothing else.
     */
    @Test
    void anAttemptConnectsOnlyToTheAddressesCheckedWhenItIsSent() throws IOException {
        WebhookReceiver receiver = WebhookReceiver.start();
        try {
            AtomicReference<String> resolved = new AtomicReference<>("11.22.33.44");
            DestinationPolicy.Resolver resolver = host -> {
                if (!host.equals("rebinding.example.test")) {
                    throw new UnknownHostException(host);
                }
                return new InetAddress[] {InetAddress.ofLiteral(resolved.get())};
            };
            URI address = URI.create("http://rebinding.example.test:"
                    + URI.create(receiver.url()).getPort() + "/hook");
            DestinationPolicy policy = new DestinationPolicy(List.of(), "test", resolver);
            assertThat(policy.allows(URI.create("http://nowhere.example.test/hook")))
                    .as("a name that does not resolve")
                    .isFalse();
            assertThat(policy.allows(address))
                    .as("outside when the destination is created")
                    .isTrue();
            resolved.set("127.0.0.1");
            assertThat(policy.allows(address)).as("inside now").isFalse();
            try (WebhookTransport transport = new WebhookTransport(policy, Duration.ofSeconds(2), 1024)) {
                assertThat(transport.post(address, Map.of(), BODY).reached()).isFalse();
            }
            assertThat(receiver.received())
                    .as("nothing reached the address inside")
                    .isEmpty();
            DestinationPolicy named = new DestinationPolicy(List.of("rebinding.example.test"), "test", resolver);
            try (WebhookTransport transport = new WebhookTransport(named, Duration.ofSeconds(2), 1024)) {
                assertThat(transport.post(address, Map.of(), BODY).status()).isEqualTo(200);
            }
            assertThat(receiver.received()).hasSize(1);
        } finally {
            receiver.stop();
        }
    }

    @Test
    void aNamedReceiverInsideIsAllowedOnlyOnALocalStackOrInTheTests() {
        for (String environment : List.of("local", "test")) {
            assertThat(new DestinationPolicy(List.of("simulator"), environment)).isNotNull();
        }
        for (String environment : new String[] {"production", "staging", ""}) {
            assertThatThrownBy(() -> new DestinationPolicy(List.of("simulator"), environment))
                    .as(environment)
                    .isInstanceOf(IllegalStateException.class);
        }
        assertThatThrownBy(() -> new DestinationPolicy(List.of("simulator"), null))
                .isInstanceOf(IllegalStateException.class);
        assertThat(new DestinationPolicy(List.of(), "production")).isNotNull();
    }

    @Test
    void noRedirectIsFollowed() throws IOException {
        WebhookReceiver target = WebhookReceiver.start();
        HttpServer redirecting = HttpServer.create(new InetSocketAddress(loopbackAddress(), 0), 0);
        redirecting.createContext("/hook", exchange -> {
            exchange.getRequestBody().readAllBytes();
            exchange.getResponseHeaders().add("Location", target.url());
            exchange.sendResponseHeaders(307, -1);
            exchange.close();
        });
        redirecting.start();
        try (WebhookTransport transport = new WebhookTransport(loopback(), Duration.ofSeconds(2), 1024)) {
            URI address =
                    URI.create("http://127.0.0.1:" + redirecting.getAddress().getPort() + "/hook");
            assertThat(transport.post(address, Map.of(), BODY).status()).isEqualTo(307);
        } finally {
            redirecting.stop(0);
            target.stop();
        }
        assertThat(target.received()).as("the address it was sent on to").isEmpty();
    }

    /**
     * A destination that answers a byte at a time keeps every read within its wait, and still the attempt ends with its
     * time, as it does when the name server does not answer; one that answers at once with an endless body has its status
     * taken, and the body read no further than the attempt's most.
     */
    @Test
    void anAttemptEndsWithinItsTimeAndReadsNoMoreOfTheAnswerThanItsMost() throws IOException {
        try (ServerSocket slow = new ServerSocket(0, 50, loopbackAddress())) {
            Thread.ofVirtual()
                    .start(() -> answer(slow, "HTTP/1.1 200 OK\r\nX-Slow: ", (out, written) -> {
                        out.write('a');
                        out.flush();
                        Thread.sleep(100);
                    }));
            long started = System.nanoTime();
            try (WebhookTransport transport = new WebhookTransport(loopback(), Duration.ofSeconds(1), 1024)) {
                URI address = URI.create("http://127.0.0.1:" + slow.getLocalPort() + "/hook");
                assertThat(transport.post(address, Map.of(), BODY).reached()).isFalse();
            }
            assertThat(since(started)).isLessThan(Duration.ofSeconds(3));
        }
        DestinationPolicy.Resolver silent = host -> {
            try {
                Thread.sleep(Duration.ofSeconds(30));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            throw new UnknownHostException(host);
        };
        long asked = System.nanoTime();
        try (WebhookTransport transport =
                new WebhookTransport(new DestinationPolicy(List.of(), "test", silent), Duration.ofSeconds(1), 1024)) {
            assertThat(transport
                            .post(URI.create("http://silent.example.test/hook"), Map.of(), BODY)
                            .reached())
                    .as("a name server that does not answer")
                    .isFalse();
        }
        assertThat(since(asked)).isLessThan(Duration.ofSeconds(3));
        AtomicLong sent = new AtomicLong();
        try (ServerSocket endless = new ServerSocket(0, 50, loopbackAddress())) {
            byte[] chunk = new byte[64 * 1024];
            Thread.ofVirtual()
                    .start(() ->
                            answer(endless, "HTTP/1.1 200 OK\r\nContent-Length: 1073741824\r\n\r\n", (out, written) -> {
                                out.write(chunk);
                                sent.addAndGet(chunk.length);
                            }));
            long started = System.nanoTime();
            try (WebhookTransport transport = new WebhookTransport(loopback(), Duration.ofSeconds(5), 1024)) {
                URI address = URI.create("http://127.0.0.1:" + endless.getLocalPort() + "/hook");
                assertThat(transport.post(address, Map.of(), BODY).status()).isEqualTo(200);
            }
            assertThat(since(started)).isLessThan(Duration.ofSeconds(3));
        }
        assertThat(sent.get())
                .as("bytes the destination could write before the attempt let go")
                .isLessThan(64L << 20);
    }

    /** The time since that reading of the clock that only moves forward, whatever the machine's date does. */
    private static Duration since(long started) {
        return Duration.ofNanos(System.nanoTime() - started);
    }

    /**
     * Refused at once, or kept waiting until the attempt's time ran out: the attempt is unreachable, with no status, no
     * error and no duration, so a destination cannot tell what is listening where. What the database keeps of it is the
     * same sentence for every reason: the reason goes to the worker's log only (ADR 172).
     */
    @Test
    void anAttemptThatDidNotReachItsDestinationDoesNotTellWhy() throws SQLException {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String key = Scenario.mobileKey(api, organization.wallet("customer"));
        WebhookReceiver late = WebhookReceiver.start();
        try {
            UUID refused = api.post("/api/v1/webhooks", destination("http://127.0.0.1:9/synthetic-hook"), Keys.fresh())
                    .expect(201)
                    .id();
            UUID waited = api.post("/api/v1/webhooks", destination(late.url()), Keys.fresh())
                    .expect(201)
                    .id();
            Scenario.pay(api, key, 70_000);
            TestEvents.publish();
            late.holdNext(1);
            Jobs.sendWebhooks();
            late.release();
            JsonNode first = firstAttempt(api, refused);
            JsonNode second = firstAttempt(api, waited);
            for (JsonNode attempt : List.of(first, second)) {
                assertThat(attempt.get("outcome").asString()).isEqualTo("unreachable");
                assertThat(attempt.get("statusCode").isNull()).isTrue();
                assertThat(attempt.get("durationMs").isNull()).isTrue();
                assertThat(attempt.get("error").isNull()).isTrue();
            }
            for (UUID webhook : List.of(refused, waited)) {
                assertThat(errorsKept(webhook))
                        .as("what the database keeps")
                        .containsOnly("The destination could not be reached.");
            }
        } finally {
            late.stop();
        }
    }

    /** The errors the database keeps for the attempts at a destination. */
    private static List<String> errorsKept(UUID webhook) throws SQLException {
        try (Connection connection = TestDatabase.connect();
                PreparedStatement query = connection.prepareStatement("""
                        SELECT a.error FROM webhooks.attempts a
                        JOIN webhooks.deliveries d ON d.id = a.delivery_id
                        WHERE d.endpoint_id = ?""")) {
            query.setObject(1, webhook);
            List<String> errors = new ArrayList<>();
            try (ResultSet rows = query.executeQuery()) {
                while (rows.next()) {
                    errors.add(rows.getString(1));
                }
            }
            assertThat(errors).as("the attempts kept").isNotEmpty();
            return errors;
        }
    }

    private static JsonNode firstAttempt(Api api, UUID webhook) {
        JsonNode delivery = api.get("/api/v1/webhooks/" + webhook + "/deliveries")
                .expect(200)
                .at("/items/0");
        return api.get("/api/v1/webhooks/" + webhook + "/deliveries/"
                        + delivery.get("id").asString())
                .expect(200)
                .at("/attempts/0");
    }

    private static Map<String, Object> destination(String url) {
        return Map.of(
                "url",
                url,
                "description",
                "Synthetic destination of the tests",
                "eventTypes",
                List.of("payment.completed"));
    }

    @FunctionalInterface
    private interface Writer {
        void write(OutputStream out, long written) throws IOException, InterruptedException;
    }

    /** Takes one connection, reads its request's head, writes the start, then writes on until the client lets go. */
    private static void answer(ServerSocket server, String start, Writer more) {
        try (Socket client = server.accept()) {
            InputStream in = client.getInputStream();
            int last = 0;
            int c;
            while ((c = in.read()) >= 0) {
                last = (last << 8) | c;
                if (last == 0x0d0a0d0a) {
                    break;
                }
            }
            OutputStream out = client.getOutputStream();
            out.write(start.getBytes(StandardCharsets.US_ASCII));
            out.flush();
            long written = 0;
            while (!Thread.currentThread().isInterrupted()) {
                more.write(out, written++);
            }
        } catch (IOException closed) {
            // The client let go: what this destination is for.
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static InetAddress loopbackAddress() {
        return InetAddress.ofLiteral("127.0.0.1");
    }
}
