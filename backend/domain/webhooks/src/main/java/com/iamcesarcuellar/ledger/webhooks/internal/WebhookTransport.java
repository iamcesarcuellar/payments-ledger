package com.iamcesarcuellar.ledger.webhooks.internal;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManager;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.client5.http.protocol.HttpClientContext;
import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.HttpHost;
import org.apache.hc.core5.http.io.entity.ByteArrayEntity;
import org.apache.hc.core5.util.Timeout;

/**
 * Sends one webhook request (ADR 170, 172). It connects only to the addresses the destination policy gives for the host
 * at that moment; follows no redirect; and keeps every attempt within its time, looking the name up, connecting, waiting
 * and reading included, and within the most of an answer it reads: past either, the connection is closed. What it answers is only
 * the status, or that the destination was not reached, whatever the reason: the reason stays in the service's own
 * records.
 */
public final class WebhookTransport implements AutoCloseable {

    /** What an attempt came to: the status the destination answered, or none when it was not reached. */
    public record Answer(Integer status, String cause) {

        static Answer unreachable(String cause) {
            return new Answer(null, cause);
        }

        public boolean reached() {
            return status != null;
        }
    }

    private final DestinationPolicy policy;
    private final Duration timeout;
    private final int maxResponseBytes;
    private final CloseableHttpClient client;
    private final ScheduledExecutorService deadlines;
    private final ExecutorService lookups = Executors.newVirtualThreadPerTaskExecutor();

    public WebhookTransport(DestinationPolicy policy, Duration timeout, int maxResponseBytes) {
        this.policy = policy;
        this.timeout = timeout;
        this.maxResponseBytes = maxResponseBytes;
        Timeout limit = Timeout.of(timeout);
        PoolingHttpClientConnectionManager connections = PoolingHttpClientConnectionManagerBuilder.create()
                .setDnsResolver(new DnsResolver() {
                    @Override
                    public InetAddress[] resolve(String host) throws UnknownHostException {
                        return lookUp(host);
                    }

                    @Override
                    public String resolveCanonicalHostname(String host) {
                        return host;
                    }
                })
                .setDefaultConnectionConfig(ConnectionConfig.custom()
                        .setConnectTimeout(limit)
                        .setSocketTimeout(limit)
                        .build())
                .setMaxConnTotal(200)
                .setMaxConnPerRoute(20)
                .build();
        this.client = HttpClients.custom()
                .setConnectionManager(connections)
                .setDefaultRequestConfig(RequestConfig.custom()
                        .setConnectionRequestTimeout(limit)
                        .setResponseTimeout(limit)
                        .setRedirectsEnabled(false)
                        .build())
                .disableRedirectHandling()
                .disableAutomaticRetries()
                .disableCookieManagement()
                .disableAuthCaching()
                .disableContentCompression()
                .setUserAgent("payments-ledger-webhooks/1")
                .build();
        this.deadlines = Executors.newSingleThreadScheduledExecutor(
                Thread.ofVirtual().name("webhook-deadlines").factory());
    }

    /** Posts the body with these headers, and answers what came of it within the attempt's time. */
    public Answer post(URI address, Map<String, String> headers, byte[] body) {
        HttpPost request = new HttpPost(address);
        headers.forEach(request::setHeader);
        request.setEntity(new ByteArrayEntity(body, ContentType.create("application/json")));
        ScheduledFuture<?> deadline = deadlines.schedule(request::cancel, timeout.toMillis(), TimeUnit.MILLISECONDS);
        ClassicHttpResponse response = null;
        try {
            response = client.executeOpen(HttpHost.create(address), request, HttpClientContext.create());
            int status = response.getCode();
            if (!readWithin(response.getEntity())) {
                request.cancel();
            }
            return new Answer(status, null);
        } catch (IOException | RuntimeException failed) {
            return Answer.unreachable(request.isCancelled() ? "the attempt ran out of time" : cause(failed));
        } finally {
            deadline.cancel(false);
            close(response, request);
        }
    }

    /**
     * The addresses the policy gives for the host, looked up within the attempt's time: a name server that does not
     * answer holds no attempt longer than any destination may.
     */
    private InetAddress[] lookUp(String host) throws UnknownHostException {
        Future<InetAddress[]> lookup = lookups.submit(() -> policy.resolve(host));
        try {
            return lookup.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (ExecutionException failed) {
            if (failed.getCause() instanceof UnknownHostException unknown) {
                throw unknown;
            }
            throw new UnknownHostException("The name could not be looked up");
        } catch (TimeoutException late) {
            lookup.cancel(true);
            throw new UnknownHostException("The name was not looked up in time");
        } catch (InterruptedException interrupted) {
            lookup.cancel(true);
            Thread.currentThread().interrupt();
            throw new UnknownHostException("The lookup was interrupted");
        }
    }

    /** Reads at most the most of an answer; false when there was more, which is left unread. */
    private boolean readWithin(HttpEntity entity) throws IOException {
        if (entity == null) {
            return true;
        }
        InputStream content = entity.getContent();
        if (content == null) {
            return true;
        }
        byte[] read = content.readNBytes(maxResponseBytes + 1);
        return read.length <= maxResponseBytes;
    }

    private static void close(ClassicHttpResponse response, HttpPost request) {
        if (response == null) {
            return;
        }
        try {
            response.close();
        } catch (IOException ignored) {
            request.cancel();
        }
    }

    /** The kind of failure, for the service's own records: its class, never its message. */
    private static String cause(Exception failed) {
        return failed instanceof DestinationPolicy.Refused
                ? "the destination resolved inside the network"
                : failed.getClass().getSimpleName();
    }

    @Override
    public void close() throws IOException {
        deadlines.shutdownNow();
        lookups.shutdownNow();
        client.close();
    }
}
