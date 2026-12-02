package com.iamcesarcuellar.ledger.tests.stack;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Await;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.Stack;
import com.iamcesarcuellar.ledger.testing.StackScenario;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import com.iamcesarcuellar.ledger.testing.WebhookReceiver;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * The contracts that need the stack (ADR 142): the OpenAPI document the API serves is the one in the repository, and a
 * webhook delivery is what docs/events/webhooks.md says, its body, its headers and its signature, which both of that
 * document's examples of verification accept.
 */
@Tag("stack")
class ContractsTest {

    private static final Path DOCS = Path.of(System.getProperty("ledger.tests.docs", "/docs"));

    /** What the API serves at /api/v1/openapi is docs/api/openapi.json, which make openapi writes. */
    @Test
    void theApiServesTheOpenApiDocumentOfTheRepository() throws IOException {
        Path file = DOCS.resolve("api/openapi.json");
        assertThat(file).as("docs/api/openapi.json, written by make openapi").exists();
        JsonNode written = Api.JSON.readTree(Files.readString(file, StandardCharsets.UTF_8));
        JsonNode served = Api.anonymous().get("/api/v1/openapi").expect(200).json();
        assertThat(differences(written, served, ""))
                .as("what the API serves against docs/api/openapi.json "
                        + "(run make openapi after a change of the API, and declare an incompatible one)")
                .isEmpty();
    }

    /**
     * A delivery is a POST of the event, byte for byte as the outbox holds it, with the event's identifier and type, the
     * attempt's instant and a v1 signature; the signature verifies with the destination's secret through the document's
     * Java example and through its shell example, and a body changed by one byte does not.
     */
    @Test
    void aWebhookDeliveryIsWhatTheDocumentSaysAndItsExamplesVerifyIt() throws Exception {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        WebhookReceiver receiver = WebhookReceiver.onTheStack();
        try {
            Api.Reply destination = api.post(
                            "/api/v1/webhooks",
                            Map.of(
                                    "url",
                                    receiver.url(),
                                    "description",
                                    "The tests' receiver",
                                    "eventTypes",
                                    List.of("payment.completed")),
                            Keys.fresh())
                    .expect(201);
            String secret = destination.string("/secret");
            String key = StackScenario.mobileKey(api, FlowsTest.merchant(organization));
            JsonNode payment = StackScenario.pay(api, key, 250_000);
            WebhookReceiver.Received delivery = Await.value(
                    "the delivery at the tests' receiver",
                    StackScenario.WAIT,
                    () -> receiver.received().stream().findFirst().orElse(null));
            String message = Stack.jdbc()
                    .sql("""
                            SELECT message FROM common.outbox WHERE organization_id = :org AND event_type = 'payment.completed'""")
                    .param("org", organization.id)
                    .query(String.class)
                    .single();
            JsonNode event = Api.JSON.readTree(message);

            assertThat(delivery.method()).isEqualTo("POST");
            assertThat(delivery.body()).as("the event as the outbox holds it").isEqualTo(message);
            assertThat(event.at("/data/paymentId").asString())
                    .isEqualTo(payment.path("id").asString());
            assertThat(delivery.header("Content-Type")).startsWith("application/json");
            assertThat(delivery.header("Ledger-Event-Id"))
                    .isEqualTo(event.path("id").asString());
            assertThat(delivery.header("Ledger-Event-Type")).isEqualTo("payment.completed");
            long timestamp = Long.parseLong(delivery.header("Ledger-Timestamp"));
            assertThat(Math.abs(Instant.now().getEpochSecond() - timestamp))
                    .as("the attempt's instant")
                    .isLessThan(300);
            assertThat(delivery.header("Ledger-Signature")).matches("v1=[0-9a-f]{64}");
            assertThat(delivery.header("traceparent"))
                    .as("no trace context goes to the receiver")
                    .isNull();

            Object verifier = javaExample(secret);
            var verify =
                    verifier.getClass().getMethod("verify", String.class, String.class, String.class, byte[].class);
            assertThat(verify.invoke(
                            verifier,
                            delivery.header("Ledger-Event-Id"),
                            delivery.header("Ledger-Timestamp"),
                            delivery.header("Ledger-Signature"),
                            delivery.raw()))
                    .as("the Java example")
                    .isEqualTo(true);
            byte[] changed = delivery.raw().clone();
            changed[changed.length - 2] = (byte) (changed[changed.length - 2] == '0' ? '1' : '0');
            assertThat(verify.invoke(
                            verifier,
                            delivery.header("Ledger-Event-Id"),
                            delivery.header("Ledger-Timestamp"),
                            delivery.header("Ledger-Signature"),
                            changed))
                    .as("the Java example, a byte changed")
                    .isEqualTo(false);
            assertThat(shellExample(secret, delivery, delivery.raw()))
                    .as("the shell example")
                    .contains("the signature matches");
            assertThat(shellExample(secret, delivery, changed))
                    .as("the shell example, a byte changed")
                    .contains("the signature does not match");
        } finally {
            receiver.stop();
        }
    }

    /** The Java example of the document, compiled and built with the secret. */
    private static Object javaExample(String secret) throws Exception {
        String source = block(DOCS.resolve("events/webhooks.md"), "java", "### In Java");
        Path directory = Files.createTempDirectory("webhook-example");
        Path file = directory.resolve("WebhookSignatureVerifier.java");
        Files.writeString(file, source, StandardCharsets.UTF_8);
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        assertThat(compiler.run(null, null, null, "-d", directory.toString(), file.toString()))
                .as("it compiles")
                .isZero();
        try (URLClassLoader loader =
                new URLClassLoader(new URL[] {directory.toUri().toURL()})) {
            return loader.loadClass("WebhookSignatureVerifier")
                    .getConstructor(String.class)
                    .newInstance(secret);
        }
    }

    /** The shell example of the document, run with the delivery's values instead of its placeholders; answers what it said. */
    private static String shellExample(String secret, WebhookReceiver.Received delivery, byte[] body) throws Exception {
        String script = block(DOCS.resolve("events/webhooks.md"), "sh", "### By hand, in a shell");
        List<String> lines = new ArrayList<>();
        for (String line : script.lines().toList()) {
            if (line.startsWith("secret=")) {
                line = "secret='" + secret + "'";
            } else if (line.startsWith("event_id=")) {
                line = "event_id='" + delivery.header("Ledger-Event-Id") + "'";
            } else if (line.startsWith("timestamp=")) {
                line = "timestamp='" + delivery.header("Ledger-Timestamp") + "'";
            } else if (line.startsWith("signature=")) {
                line = "signature='" + delivery.header("Ledger-Signature") + "'";
            }
            lines.add(line);
        }
        Path directory = Files.createTempDirectory("webhook-shell");
        Files.write(directory.resolve("body.json"), body);
        Files.writeString(directory.resolve("check.sh"), String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
        Process process = new ProcessBuilder("sh", "check.sh")
                .directory(directory.toFile())
                .redirectErrorStream(true)
                .start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(process.waitFor()).as("the shell example's exit: " + output).isZero();
        return output;
    }

    /** The first fenced block of that language after the heading. */
    private static String block(Path document, String language, String heading) throws IOException {
        String text = Files.readString(document, StandardCharsets.UTF_8);
        int start = text.indexOf(heading);
        assertThat(start).as(heading + " in " + document).isNotNegative();
        Matcher fenced = Pattern.compile("```" + language + "\\n(.*?)\\n```", Pattern.DOTALL)
                .matcher(text);
        assertThat(fenced.find(start))
                .as("a " + language + " block after " + heading)
                .isTrue();
        return fenced.group(1);
    }

    /** Where two JSON documents differ, by pointer: a member missing, extra, or with another value. */
    static List<String> differences(JsonNode expected, JsonNode actual, String at) {
        List<String> found = new ArrayList<>();
        if (expected.isObject() && actual.isObject()) {
            expected.propertyNames().forEach(name -> {
                if (!actual.has(name)) {
                    found.add(at + "/" + name + " is missing");
                } else {
                    found.addAll(differences(expected.get(name), actual.get(name), at + "/" + name));
                }
            });
            actual.propertyNames().forEach(name -> {
                if (!expected.has(name)) {
                    found.add(at + "/" + name + " is extra");
                }
            });
        } else if (expected.isArray() && actual.isArray() && expected.size() == actual.size()) {
            for (int index = 0; index < expected.size(); index++) {
                found.addAll(differences(expected.get(index), actual.get(index), at + "/" + index));
            }
        } else if (!expected.equals(actual)) {
            found.add(at + " is " + actual + " instead of " + expected);
        }
        return found;
    }
}
