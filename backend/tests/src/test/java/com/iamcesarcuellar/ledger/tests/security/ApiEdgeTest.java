package com.iamcesarcuellar.ledger.tests.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.InetAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * The API's edge (ADR 161 to 163): requests without a credential are counted per address, and a wrong token spends that
 * count; a body over its limit is refused whether or not it says its length, a JSON document too deep is refused, and
 * every list a request takes has a most; only the content type an operation expects is read and a method no operation
 * takes is refused; no error tells anything of the inside; and every answer carries the security headers, with strict
 * transport security once the request arrived over TLS.
 */
@Tag("security")
class ApiEdgeTest {

    /** What an answer never contains: names of classes and libraries, the database's words, the server's paths. */
    private static final String[] INSIDE = {
        "Exception",
        "exception",
        "java.",
        "jakarta.",
        "springframework",
        "tools.jackson",
        "com.iamcesarcuellar",
        "postgresql",
        "SQL",
        "Tomcat",
        "Apache",
        "static resource",
        "/workspace",
        "/home/",
        "/app/",
        ".java",
        "at [Source",
    };

    private static void tellsNothingOfTheInside(Api.Reply reply) {
        assertThat(reply.text()).as("the answer %d", reply.status()).doesNotContain(INSIDE);
    }

    /** A browser before signing in, from an address of its own. */
    private static Api browser() {
        Api browser = Api.anonymous();
        browser.get("/api/v1/auth/csrf").expect(204);
        return browser;
    }

    private static void tooMany(Api.Reply reply) {
        assertThat(reply.status()).as(reply.text()).isEqualTo(429);
        assertThat(reply.problem()).isEqualTo("too-many-requests");
        assertThat(reply.headers().firstValue("Retry-After")).hasValue("1");
        assertThat(reply.json().at("/retryAfter").asInt()).isEqualTo(1);
        tellsNothingOfTheInside(reply);
    }

    /** {@code [[[...]]]}, that many levels deep. */
    private static Object nested(int depth) {
        Object value = List.of();
        for (int level = 1; level < depth; level++) {
            value = List.of(value);
        }
        return value;
    }

    @Test
    void requestsWithoutACredentialAreCountedPerAddress() {
        TestApplication.CLOCK.freeze();
        try {
            Api browser = Api.anonymous();
            for (int request = 1; request <= 60; request++) {
                browser.get("/api/v1/auth/csrf").expect(204);
            }
            tooMany(browser.get("/api/v1/auth/csrf"));
            Api.anonymous().get("/api/v1/auth/csrf").expect(204);
            TestApplication.CLOCK.advance(Duration.ofSeconds(1));
            browser.get("/api/v1/auth/csrf").expect(204);
            tooMany(browser.get("/api/v1/auth/csrf"));
        } finally {
            TestApplication.CLOCK.resume();
        }
    }

    @Test
    void aWrongApiTokenSpendsTheCountOfItsAddress() {
        TestApplication.CLOCK.freeze();
        try {
            String origin = Api.nextOrigin();
            Api guesser = Api.token("ledger_not-a-token-of-anybody", null).from(origin);
            for (int guess = 1; guess <= 60; guess++) {
                assertThat(guesser.get("/api/v1/me").status())
                        .as("guess " + guess)
                        .isEqualTo(401);
            }
            tooMany(guesser.get("/api/v1/me"));
            tooMany(Api.anonymous().from(origin).get("/api/v1/auth/csrf"));
        } finally {
            TestApplication.CLOCK.resume();
        }
    }

    @Test
    void aBodyThatSaysItIsOverTheLimitIsRefusedBeforeItIsRead() throws IOException {
        Api.Reply refused = browser()
                .request("POST", "/api/v1/auth/login")
                .body(Map.of("email", "person@example.test", "password", "a".repeat(1024 * 1024)))
                .send();
        assertThat(refused.status()).as(refused.text()).isEqualTo(413);
        assertThat(refused.problem()).isEqualTo("request-too-large");
        assertThat(refused.json().at("/maxBytes").asLong()).isEqualTo(1024 * 1024);
        assertThat(refused.headers().firstValue("X-Content-Type-Options")).hasValue("nosniff");
        tellsNothingOfTheInside(refused);
        // Only the head is sent, and no byte of the body: the refusal comes all the same, so nothing waited to read it.
        String answer = headOnly(
                "POST /api/v1/auth/login HTTP/1.1",
                "Content-Type: application/json",
                "Content-Length: " + 2 * 1024 * 1024);
        assertThat(answer).startsWith("HTTP/1.1 413");
    }

    @Test
    void aBodySentWithoutItsLengthIsCutAtTheLimit() {
        TestOrg organization = TestOrg.create();
        Api.Reply refused = organization
                .owner()
                .request("PATCH", "/api/v1/organization")
                .body(Map.of("name", "b".repeat(1536 * 1024)))
                .chunked()
                .send();
        assertThat(refused.status()).as(refused.text()).isEqualTo(413);
        assertThat(refused.problem()).isEqualTo("request-too-large");
        tellsNothingOfTheInside(refused);
        assertThat(organization.owner().get("/api/v1/organization").expect(200).string("/name"))
                .doesNotStartWith("bbb");
    }

    /**
     * The extra member is not one the operation reads: only its shape refuses it, too deep, with too long a name or with
     * too many digits; within the limits it is ignored.
     */
    @Test
    void aJsonDocumentPastItsLimitsOfShapeIsRefused() {
        TestOrg organization = TestOrg.create();
        Api owner = organization.owner();
        List<Map<String, Object>> refused = List.of(
                Map.of("name", "Synthetic deep", "extra", nested(40)),
                Map.of("name", "Synthetic long name", "x".repeat(300), true),
                Map.of("name", "Synthetic long number", "extra", new BigInteger("9".repeat(70))));
        for (Map<String, Object> body : refused) {
            Api.Reply answer = owner.patch("/api/v1/organization", body);
            assertThat(answer.status())
                    .as(body.get("name") + " → " + answer.text())
                    .isEqualTo(400);
            assertThat(answer.problem()).isEqualTo("malformed-request");
            tellsNothingOfTheInside(answer);
        }
        owner.patch(
                        "/api/v1/organization",
                        Map.of(
                                "name",
                                "Synthetic within the limits",
                                "extra",
                                nested(30),
                                "y".repeat(250),
                                true,
                                "number",
                                new BigInteger("9".repeat(60))))
                .expect(200);
    }

    @Test
    void aListLongerThanItsMostIsRefused() {
        TestOrg organization = TestOrg.create();
        Api owner = organization.owner();
        Api.Reply scopes = owner.post(
                "/api/v1/organization/tokens",
                Map.of("name", "Synthetic token", "scopes", Collections.nCopies(65, "entries.view")));
        assertThat(scopes.status()).as(scopes.text()).isEqualTo(400);
        assertThat(scopes.problem()).isEqualTo("invalid-request");
        assertThat(scopes.json().at("/errors/0/pointer").asString()).isEqualTo("#/scopes");
        Api.Reply types = owner.post(
                "/api/v1/webhooks",
                Map.of(
                        "url",
                        "http://127.0.0.1:9/synthetic-hook",
                        "description",
                        "Synthetic destination of the tests",
                        "eventTypes",
                        Collections.nCopies(65, "payment.completed")));
        assertThat(types.status()).as(types.text()).isEqualTo(400);
        assertThat(types.problem()).isEqualTo("invalid-request");
        assertThat(types.json().at("/errors/0/pointer").asString()).isEqualTo("#/eventTypes");
    }

    @Test
    void onlyTheContentTypeAnOperationExpectsIsRead() {
        TestOrg organization = TestOrg.create();
        Api owner = organization.owner();
        for (String type : new String[] {"text/plain", "application/xml", "application/x-www-form-urlencoded", null}) {
            Api.Reply refused = owner.request("PATCH", "/api/v1/organization")
                    .body("{\"name\":\"Synthetic by " + type + "\"}")
                    .contentType(type)
                    .send();
            assertThat(refused.status()).as(type + " → " + refused.text()).isEqualTo(415);
            tellsNothingOfTheInside(refused);
        }
        assertThat(owner.get("/api/v1/organization").expect(200).string("/name"))
                .doesNotStartWith("Synthetic by");
    }

    @Test
    void aMethodNoOperationTakesIsRefused() throws IOException {
        TestOrg organization = TestOrg.create();
        Api owner = organization.owner();
        Api.Reply put = owner.request("PUT", "/api/v1/organization")
                .body(Map.of("name", "Synthetic put"))
                .send();
        assertThat(put.status()).as(put.text()).isEqualTo(405);
        assertThat(put.headers().firstValue("Allow")).isPresent();
        tellsNothingOfTheInside(put);
        Api.Reply delete = owner.delete("/api/v1/me");
        assertThat(delete.status()).as(delete.text()).isEqualTo(405);
        tellsNothingOfTheInside(delete);
        String trace = raw("TRACE /api/v1/me HTTP/1.1");
        assertThat(trace).startsWith("HTTP/1.1 405").doesNotContain(INSIDE);
    }

    @Test
    void noErrorTellsAnythingOfTheInside() throws IOException {
        TestOrg organization = TestOrg.create();
        Api owner = organization.owner();
        List<Api.Reply> answers = new ArrayList<>();
        answers.add(owner.request("PATCH", "/api/v1/organization")
                .body("{\"name\":")
                .send());
        answers.add(owner.patch("/api/v1/organization", Map.of("name", Map.of("first", 1))));
        answers.add(owner.patch("/api/v1/organization", Map.of("name", "Synthetic\u0000name")));
        answers.add(owner.request("POST", "/api/v1/entries")
                .body("{\"description\":\"Synthetic\",\"lines\":[{\"amount\":1" + "0".repeat(80) + "}]}")
                .send());
        answers.add(owner.get("/api/v1/entries/not-an-identifier"));
        answers.add(owner.get("/api/v1/nothing-is-here"));
        answers.add(Api.anonymous().get("/api/v1/me"));
        for (Api.Reply answer : answers) {
            assertThat(answer.status()).as(answer.text()).isBetween(400, 499);
            assertThat(answer.headers().firstValue("Content-Type").orElse(""))
                    .as("a problem, typed or described by its status alone → " + answer.text())
                    .startsWith("application/problem+json");
            tellsNothingOfTheInside(answer);
        }
        String broken = raw("GET /api/v1/%zz HTTP/1.1");
        assertThat(broken).startsWith("HTTP/1.1 400").doesNotContain(INSIDE);
    }

    /** Up or down, and the names of the probes' groups: never the parts a service is made of, nor their details. */
    @Test
    void healthSaysUpAndNothingMore() {
        for (String path : List.of("/actuator/health", "/actuator/health/readiness", "/actuator/health/liveness")) {
            JsonNode health = Api.anonymous().get(path).expect(200).json();
            List<String> members = new ArrayList<>(health.propertyNames());
            assertThat(members).as(path).contains("status").isSubsetOf("status", "groups");
            assertThat(health.get("status").asString()).as(path).isEqualTo("UP");
            List<String> groups = new ArrayList<>();
            health.path("groups").forEach(group -> groups.add(group.asString()));
            assertThat(groups).as(path).isSubsetOf("liveness", "readiness");
        }
    }

    @Test
    void everyAnswerOfTheApiCarriesTheSecurityHeaders() {
        for (Api.Reply answer : List.of(
                Api.anonymous().get("/api/v1/auth/settings").expect(200),
                Api.anonymous().get("/api/v1/me"),
                TestOrg.create().owner().get("/api/v1/organization").expect(200))) {
            assertThat(answer.headers().firstValue("Content-Security-Policy"))
                    .hasValue("default-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'");
            assertThat(answer.headers().firstValue("X-Content-Type-Options")).hasValue("nosniff");
            assertThat(answer.headers().firstValue("X-Frame-Options")).hasValue("DENY");
            assertThat(answer.headers().firstValue("Referrer-Policy")).hasValue("no-referrer");
            assertThat(answer.headers().firstValue("Cross-Origin-Resource-Policy"))
                    .hasValue("same-origin");
            assertThat(answer.headers().firstValue("Permissions-Policy").orElse(""))
                    .contains("camera=()", "geolocation=()", "microphone=()", "payment=()");
            assertThat(answer.headers().firstValue("Strict-Transport-Security"))
                    .as("plain HTTP: strict transport means nothing there")
                    .isEmpty();
        }
    }

    @Test
    void anAnswerToARequestThatArrivedOverTlsAsksBrowsersToKeepToIt() {
        Api.Reply answer = Api.anonymous()
                .request("GET", "/api/v1/auth/settings")
                .header("X-Forwarded-Proto", "https")
                .send();
        assertThat(answer.status()).isEqualTo(200);
        assertThat(answer.headers().firstValue("Strict-Transport-Security")).hasValue("max-age=31536000");
    }

    /** One request written by hand, for what an HTTP client refuses to send; answers the whole answer as text. */
    private static String raw(String requestLine) throws IOException {
        try (Socket socket = new Socket(InetAddress.getByAddress(new byte[] {127, 0, 0, 1}), TestApplication.port())) {
            socket.setSoTimeout(10_000);
            OutputStream out = socket.getOutputStream();
            out.write((requestLine + "\r\nHost: 127.0.0.1\r\nConnection: close\r\n\r\n")
                    .getBytes(StandardCharsets.US_ASCII));
            out.flush();
            InputStream in = socket.getInputStream();
            return new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
        }
    }

    /**
     * Sends the head of a request and nothing after it, and reads the head of the answer: an answer that waits for the
     * body never comes, and the read ends in a timeout.
     */
    private static String headOnly(String requestLine, String... headers) throws IOException {
        try (Socket socket = new Socket(InetAddress.getByAddress(new byte[] {127, 0, 0, 1}), TestApplication.port())) {
            socket.setSoTimeout(10_000);
            StringBuilder head = new StringBuilder(requestLine).append("\r\nHost: 127.0.0.1\r\n");
            for (String header : headers) {
                head.append(header).append("\r\n");
            }
            OutputStream out = socket.getOutputStream();
            out.write(head.append("\r\n").toString().getBytes(StandardCharsets.US_ASCII));
            out.flush();
            InputStream in = socket.getInputStream();
            StringBuilder answer = new StringBuilder();
            for (int read = in.read(); read >= 0; read = in.read()) {
                answer.append((char) read);
                if (answer.toString().endsWith("\r\n\r\n")) {
                    break;
                }
            }
            return answer.toString();
        }
    }
}
