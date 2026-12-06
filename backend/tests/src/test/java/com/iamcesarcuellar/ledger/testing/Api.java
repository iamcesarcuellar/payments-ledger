package com.iamcesarcuellar.ledger.testing;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A client of the tests' server, as the panel or a system calls it: with a person's session (its cookie and the CSRF
 * token on every write, as the panel sends them) or with an API token, the active organization in its header and an
 * idempotency key when given. Every request is real HTTP on the tests' container.
 */
public final class Api {

    public static final JsonMapper JSON = JsonMapper.builder().build();

    private static final HttpClient HTTP =
            client().followRedirects(HttpClient.Redirect.NEVER).build();

    /**
     * The tests' HTTP client: HTTP/1.1, ten seconds to connect, and, when the run names the certificate of an authority
     * ({@code -Dledger.tests.authority}, a PEM file), only that authority trusted over HTTPS: the local cluster's entrance
     * answers with a certificate its environment signed (ADR 201).
     */
    static HttpClient.Builder client() {
        HttpClient.Builder builder =
                HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(10));
        String authority = System.getProperty("ledger.tests.authority", "");
        if (!authority.isBlank()) {
            builder.sslContext(trusting(Path.of(authority.strip())));
        }
        return builder;
    }

    private static SSLContext trusting(Path pem) {
        try (InputStream certificates = Files.newInputStream(pem)) {
            KeyStore store = KeyStore.getInstance(KeyStore.getDefaultType());
            store.load(null, null);
            int index = 0;
            for (Certificate certificate :
                    CertificateFactory.getInstance("X.509").generateCertificates(certificates)) {
                store.setCertificateEntry("authority-" + index++, certificate);
            }
            TrustManagerFactory trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            trust.init(store);
            SSLContext context = SSLContext.getInstance("TLS");
            context.init(null, trust.getTrustManagers(), null);
            return context;
        } catch (IOException | GeneralSecurityException unreadable) {
            throw new IllegalStateException("The authority in " + pem + " cannot be trusted", unreadable);
        }
    }

    /** An answer: its status, its headers and its body, read as JSON when it is JSON. */
    public record Reply(int status, HttpHeaders headers, byte[] bytes, JsonNode json) {

        public String text() {
            return new String(bytes, StandardCharsets.UTF_8);
        }

        /** The problem's type after its #, for an RFC 9457 answer; empty otherwise. */
        public String problem() {
            JsonNode type = json == null ? null : json.get("type");
            if (type == null || type.isNull()) {
                return "";
            }
            String text = type.asString();
            return text.contains("#") ? text.substring(text.indexOf('#') + 1) : text;
        }

        public JsonNode at(String pointer) {
            return json.at(pointer);
        }

        public String string(String pointer) {
            JsonNode node = json.at(pointer);
            return node.isMissingNode() || node.isNull() ? null : node.asString();
        }

        public long number(String pointer) {
            return json.at(pointer).asLong();
        }

        public UUID id() {
            return UUID.fromString(string("/id"));
        }

        public boolean replayed() {
            return headers.firstValue("Idempotent-Replayed").map("true"::equals).orElse(false);
        }

        /** This answer, after checking its status; the message carries the body when it is not the one expected. */
        public Reply expect(int wanted) {
            if (status != wanted) {
                throw new AssertionError("Expected " + wanted + " but the API answered " + status + ": " + text());
            }
            return this;
        }
    }

    private static final AtomicInteger ORIGINS = new AtomicInteger();

    private final Map<String, String> cookies;
    private final String bearer;
    private final UUID organization;
    private final String origin;

    private Api(Map<String, String> cookies, String bearer, UUID organization, String origin) {
        this.cookies = cookies;
        this.bearer = bearer;
        this.organization = organization;
        this.origin = origin;
    }

    /** A client with no credential, that keeps the cookies the server sets (a browser before signing in). */
    public static Api anonymous() {
        return new Api(new ConcurrentHashMap<>(), null, null, nextOrigin());
    }

    /** A system's client: an API token, no cookie. */
    public static Api token(String secret, UUID organization) {
        return new Api(Map.of(), secret, organization, nextOrigin());
    }

    /** The same credential, acting in another organization (or in none). */
    public Api in(UUID organizationId) {
        return new Api(cookies, bearer, organizationId, origin);
    }

    /** The same credential, from another address. */
    public Api from(String address) {
        return new Api(cookies, bearer, organization, address);
    }

    /**
     * The address this client's requests come from, as the panel's web server tells the API (X-Forwarded-For, ADR 155):
     * each client has its own, from the block set apart for tests of networks (198.18.0.0/15), so the limits per address
     * of one test never reach another's. Against the stack, its web server tells the runner's own address instead.
     */
    public String origin() {
        return origin;
    }

    /** A new address of the block for tests of networks, never given before in this run. */
    public static String nextOrigin() {
        int number = ORIGINS.incrementAndGet() & 0x1FFFF;
        return "198." + (18 + (number >> 16)) + "." + ((number >> 8) & 0xFF) + "." + (number & 0xFF);
    }

    public UUID organization() {
        return organization;
    }

    public Reply get(String path) {
        return request("GET", path).send();
    }

    public Reply post(String path, Object body) {
        return request("POST", path).body(body).send();
    }

    public Reply post(String path, Object body, String key) {
        return request("POST", path).body(body).key(key).send();
    }

    public Reply put(String path, Object body) {
        return request("PUT", path).body(body).send();
    }

    public Reply patch(String path, Object body) {
        return request("PATCH", path).body(body).send();
    }

    public Reply delete(String path) {
        return request("DELETE", path).send();
    }

    public Request request(String method, String path) {
        return new Request(method, path);
    }

    /** One request, built and sent. */
    public final class Request {

        private final String method;
        private final String path;
        private byte[] body;
        private String contentType = "application/json";
        private final Map<String, String> headers = new LinkedHashMap<>();
        private final java.util.Set<String> omitted = new java.util.HashSet<>();
        private Duration timeout = Duration.ofSeconds(60);
        private boolean chunked;

        private Request(String method, String path) {
            this.method = method;
            this.path = path;
        }

        public Request body(Object value) {
            if (value instanceof Map<?, ?> fields) {
                fields.forEach((name, field) -> {
                    if (name instanceof String text
                            && text.toLowerCase(java.util.Locale.ROOT).contains("password")
                            && field instanceof String password) {
                        UsedSecrets.note(password);
                    }
                });
            }
            if (value != null) {
                this.body = value instanceof byte[] bytes
                        ? bytes
                        : value instanceof String text
                                ? text.getBytes(StandardCharsets.UTF_8)
                                : JSON.writeValueAsBytes(value);
            }
            return this;
        }

        public Request contentType(String type) {
            this.contentType = type;
            return this;
        }

        /** Sends the body in chunks, without saying its length beforehand. */
        public Request chunked() {
            this.chunked = true;
            return this;
        }

        /** The idempotency key, sent as a Structured Field string as the panel does. */
        public Request key(String key) {
            if (key != null) {
                headers.put("Idempotency-Key", "\"" + key + "\"");
            }
            return this;
        }

        /** A header of the test's own; it replaces the one the client would send by itself under that name. */
        public Request header(String name, String value) {
            headers.put(name, value);
            return this;
        }

        /** Leaves out a header the client would send by itself (the CSRF token of a session, for one). */
        public Request without(String name) {
            omitted.add(name.toLowerCase(java.util.Locale.ROOT));
            return this;
        }

        /** Arms the tests' point of failure for this request: its connection is cut at that step (ADR 127). */
        public Request cutAtStep(int step) {
            headers.put(FaultPoint.HEADER, Integer.toString(step));
            return this;
        }

        public Request timeout(Duration wait) {
            this.timeout = wait;
            return this;
        }

        public Reply send() {
            HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(base() + path))
                    .timeout(timeout)
                    .header("Accept", "application/json, application/problem+json, text/csv, application/xml");
            if (bearer != null) {
                UsedSecrets.note(bearer);
                builder.header("Authorization", "Bearer " + bearer);
            }
            // One copy of the jar for the whole request, taken under the lock an answer's cookies are kept under:
            // requests
            // of one session at once never send a cookie and a CSRF token taken at two moments, nor a jar halfway
            // through
            // an answer's cookies.
            Map<String, String> jar;
            synchronized (cookies) {
                jar = Map.copyOf(cookies);
            }
            if (!jar.isEmpty()) {
                StringBuilder cookie = new StringBuilder();
                jar.forEach((name, value) -> cookie.append(cookie.isEmpty() ? "" : "; ")
                        .append(name)
                        .append('=')
                        .append(value));
                builder.header("Cookie", cookie.toString());
                // The CSRF cookie carries the __Host- prefix when cookies are secure (ADR 158), and its plain name on
                // plain HTTP.
                String csrf = jar.getOrDefault("__Host-XSRF-TOKEN", jar.get("XSRF-TOKEN"));
                if (csrf != null && !omitted.contains("x-xsrf-token")) {
                    builder.header("X-XSRF-TOKEN", csrf);
                }
            }
            if (organization != null) {
                builder.header("Organization-Id", organization.toString());
            }
            if (!omitted.contains("x-forwarded-for")) {
                builder.header("X-Forwarded-For", origin);
            }
            // setHeader, not header: a test's own value replaces the client's instead of travelling as a second one.
            headers.forEach(builder::setHeader);
            if (body != null) {
                if (contentType != null) {
                    builder.header("Content-Type", contentType);
                }
                byte[] sent = body;
                builder.method(
                        method,
                        chunked
                                ? HttpRequest.BodyPublishers.ofInputStream(() -> new java.io.ByteArrayInputStream(sent))
                                : HttpRequest.BodyPublishers.ofByteArray(sent));
            } else {
                builder.method(method, HttpRequest.BodyPublishers.noBody());
            }
            HttpResponse<byte[]> response;
            try {
                response = HTTP.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
            } catch (IOException failed) {
                throw new java.io.UncheckedIOException(method + " " + path + " got no answer", failed);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("Interrupted while waiting for " + method + " " + path, interrupted);
            }
            keepCookies(response.headers());
            byte[] bytes = response.body() == null ? new byte[0] : response.body();
            JsonNode json = null;
            String type = response.headers().firstValue("Content-Type").orElse("");
            if (bytes.length > 0 && type.contains("json")) {
                json = JSON.readTree(bytes);
                // A secret an answer shows once: an API token's or a webhook's.
                if (json.path("secret").isString()) {
                    UsedSecrets.note(json.path("secret").asString());
                }
            }
            Reply reply = new Reply(response.statusCode(), response.headers(), bytes, json);
            ProblemsSeen.record(reply);
            return reply;
        }
    }

    /**
     * Where the requests go: the tests' own application, or the stack under test when the run names its address
     * ({@code -Dledger.tests.api}, ADR 143), which the panel's web server fronts as it does for a browser.
     */
    public static String base() {
        String stack = System.getProperty("ledger.tests.api", "");
        return stack.isBlank() ? "http://127.0.0.1:" + TestApplication.port() : stack.strip();
    }

    /** The value of a cookie of this session's jar, or null when it holds none of that name. */
    public String cookie(String name) {
        synchronized (cookies) {
            return cookies.get(name);
        }
    }

    /** Keeps an answer's cookies all at once, as a browser does: no request sees the jar between two of them. */
    private void keepCookies(HttpHeaders headers) {
        if (!(cookies instanceof ConcurrentHashMap<String, String> jar)) {
            return;
        }
        synchronized (cookies) {
            for (String cookie : headers.allValues("Set-Cookie")) {
                String[] parts = cookie.split(";", -1);
                int separator = parts[0].indexOf('=');
                String name = parts[0].substring(0, separator).strip();
                String value = parts[0].substring(separator + 1).strip();
                boolean expired = false;
                for (int index = 1; index < parts.length; index++) {
                    if (parts[index].strip().equalsIgnoreCase("Max-Age=0")) {
                        expired = true;
                    }
                }
                if (value.isEmpty() || expired) {
                    jar.remove(name);
                } else {
                    UsedSecrets.note(value);
                    jar.put(name, value);
                }
            }
        }
    }
}
