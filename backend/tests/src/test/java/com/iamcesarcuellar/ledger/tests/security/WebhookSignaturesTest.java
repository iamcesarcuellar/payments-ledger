package com.iamcesarcuellar.ledger.tests.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.webhooks.internal.WebhookSignatures;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A webhook's signature carries the instant it was sent at, and the guide says how far from the receiver's clock it
 * may be: 5 minutes, behind or ahead (ADR 171). The guide's own example of verification is compiled and run as a receiver
 * would: it takes a fresh signature, and refuses one for another instant, one out of the margin either way, and one over
 * another body.
 */
@Tag("security")
class WebhookSignaturesTest {

    private static final Path DOCS = Path.of(System.getProperty("ledger.tests.docs", "/docs"));

    @Test
    void theGuidesExampleTakesAFreshSignatureAndRefusesOneOutOfItsMargin() throws Exception {
        String guide = Files.readString(DOCS.resolve("events/webhooks.md"), StandardCharsets.UTF_8);
        int start = guide.indexOf("```java\n") + "```java\n".length();
        String example = guide.substring(start, guide.indexOf("```", start));
        Path folder = Files.createTempDirectory("verifier");
        Path source = folder.resolve("WebhookSignatureVerifier.java");
        Files.writeString(source, example, StandardCharsets.UTF_8);
        int compiled =
                ToolProvider.getSystemJavaCompiler().run(null, null, null, "-d", folder.toString(), source.toString());
        assertThat(compiled).as("the guide's example compiles").isZero();

        String secret = WebhookSignatures.newSecret();
        UUID event = UUID.randomUUID();
        String body = "{\"id\":\"" + event + "\",\"type\":\"payment.completed\",\"synthetic\":true}";
        byte[] raw = body.getBytes(StandardCharsets.UTF_8);
        long now = Instant.now().getEpochSecond();
        try (URLClassLoader loader =
                new URLClassLoader(new URL[] {folder.toUri().toURL()}, null)) {
            Class<?> type = loader.loadClass("WebhookSignatureVerifier");
            Object verifier = type.getConstructor(String.class).newInstance(secret);
            Method verify = type.getMethod("verify", String.class, String.class, String.class, byte[].class);
            String fresh = WebhookSignatures.sign(secret, event, now, body);
            assertThat(verify.invoke(verifier, event.toString(), Long.toString(now), fresh, raw))
                    .as("fresh")
                    .isEqualTo(true);
            assertThat(verify.invoke(verifier, event.toString(), Long.toString(now - 1), fresh, raw))
                    .as("the same signature for another instant")
                    .isEqualTo(false);
            assertThat(verify.invoke(
                            verifier,
                            event.toString(),
                            Long.toString(now - 240),
                            WebhookSignatures.sign(secret, event, now - 240, body),
                            raw))
                    .as("four minutes behind")
                    .isEqualTo(true);
            for (long away : new long[] {-360, 360}) {
                assertThat(verify.invoke(
                                verifier,
                                event.toString(),
                                Long.toString(now + away),
                                WebhookSignatures.sign(secret, event, now + away, body),
                                raw))
                        .as("six minutes " + (away < 0 ? "behind" : "ahead"))
                        .isEqualTo(false);
            }
            assertThat(verify.invoke(
                            verifier,
                            event.toString(),
                            Long.toString(now),
                            fresh,
                            body.replace("true", "false").getBytes(StandardCharsets.UTF_8)))
                    .as("another body")
                    .isEqualTo(false);
        }
    }
}
