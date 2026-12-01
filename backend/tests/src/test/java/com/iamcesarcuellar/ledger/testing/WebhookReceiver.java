package com.iamcesarcuellar.ledger.testing;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * A destination of webhooks in the tests: an HTTP server of the JDK on the tests' container, which keeps every delivery
 * it receives with its headers. It may answer the next ones with an error, or hold them without an answer until the test
 * lets them go, so that the sender's wait runs out (a destination that times out) without the test sleeping, or so that
 * the test acts while an attempt is out; a held delivery let go is answered with an error if one is due.
 */
public final class WebhookReceiver {

    /** One delivery as the destination received it. */
    public record Received(Map<String, List<String>> headers, String body, byte[] raw, String method) {

        public String header(String name) {
            return headers.entrySet().stream()
                    .filter(entry -> entry.getKey().equalsIgnoreCase(name))
                    .map(entry -> entry.getValue().getFirst())
                    .findFirst()
                    .orElse(null);
        }
    }

    private final HttpServer server;
    private final List<Received> received = new CopyOnWriteArrayList<>();
    private final AtomicInteger failures = new AtomicInteger();
    private final AtomicInteger holds = new AtomicInteger();
    private volatile CountDownLatch released = new CountDownLatch(1);

    private final String advertised;

    private WebhookReceiver(HttpServer server, String advertised) {
        this.server = server;
        this.advertised = advertised;
    }

    public static WebhookReceiver start() {
        return start("127.0.0.1", "127.0.0.1");
    }

    /**
     * A receiver the stack's workers reach (ADR 143): it listens on every address of the runner, and is reached at the
     * runner's own address on the stack's network.
     */
    public static WebhookReceiver onTheStack() {
        try {
            return start("0.0.0.0", java.net.InetAddress.getLocalHost().getHostAddress());
        } catch (java.net.UnknownHostException unknown) {
            throw new IllegalStateException("The runner's own address on the stack's network is unknown", unknown);
        }
    }

    private static WebhookReceiver start(String listen, String advertised) {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(listen, 0), 0);
            WebhookReceiver receiver = new WebhookReceiver(server, advertised);
            server.createContext("/hook", exchange -> {
                byte[] body = exchange.getRequestBody().readAllBytes();
                receiver.received.add(new Received(
                        Map.copyOf(exchange.getRequestHeaders()),
                        new String(body, StandardCharsets.UTF_8),
                        body,
                        exchange.getRequestMethod()));
                int status = 200;
                if (receiver.holds.getAndUpdate(count -> Math.max(0, count - 1)) > 0) {
                    try {
                        receiver.released.await(2, TimeUnit.MINUTES);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                }
                // A held delivery may be answered with an error too, once it is let go.
                if (receiver.failures.getAndUpdate(count -> Math.max(0, count - 1)) > 0) {
                    status = 500;
                }
                try {
                    exchange.sendResponseHeaders(status, -1);
                } catch (IOException gone) {
                    // The sender gave up waiting: what a destination that times out looks like from its side.
                }
                exchange.close();
            });
            server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
            server.start();
            return receiver;
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
    }

    public String url() {
        return "http://" + advertised + ":" + server.getAddress().getPort() + "/hook";
    }

    /** The next {@code count} deliveries are answered 500. */
    public void failNext(int count) {
        failures.set(count);
    }

    /** The next {@code count} deliveries get no answer until {@link #release()}. */
    public void holdNext(int count) {
        released = new CountDownLatch(1);
        holds.set(count);
    }

    public void release() {
        released.countDown();
    }

    public List<Received> received() {
        return List.copyOf(received);
    }

    public void stop() {
        release();
        server.stop(0);
    }
}
