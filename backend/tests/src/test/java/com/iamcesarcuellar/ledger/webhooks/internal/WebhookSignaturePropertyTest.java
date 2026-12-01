package com.iamcesarcuellar.ledger.webhooks.internal;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Property;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.SplittableRandom;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Webhooks (ADR 81, docs/events/webhooks.md): a delivery's signature verifies, as a receiver checks it, with its
 * destination's secret; and it fails with any change of the body, of the instant, of the event's identifier or of the
 * secret. The receiver's check is written here from the documented scheme, apart from the product's code.
 */
@Tag("unit")
@Tag("properties")
class WebhookSignaturePropertyTest {

    record Delivery(String secret, UUID eventId, long timestamp, String body, int change) {}

    @Test
    void aSignatureVerifiesWithItsSecretAndFailsWithAnyChange() {
        Property.of("webhook signatures", WebhookSignaturePropertyTest::delivery)
                .cases(1000, 10000)
                .check(delivery -> {
                    String header = WebhookSignatures.sign(
                            delivery.secret(), delivery.eventId(), delivery.timestamp(), delivery.body());
                    assertThat(verifies(
                                    header,
                                    delivery.secret(),
                                    delivery.eventId(),
                                    delivery.timestamp(),
                                    delivery.body()))
                            .as("the receiver's check with the secret")
                            .isTrue();
                    assertThat(WebhookSignatures.sign(
                                    delivery.secret(), delivery.eventId(), delivery.timestamp(), delivery.body()))
                            .as("the same delivery signs the same")
                            .isEqualTo(header);
                    String body = delivery.body();
                    String secret = delivery.secret();
                    UUID eventId = delivery.eventId();
                    long timestamp = delivery.timestamp();
                    switch (delivery.change() % 4) {
                        case 0 -> body = changeOne(body, delivery.change());
                        case 1 -> timestamp += delivery.change() % 2 == 0 ? 1 : -1;
                        case 2 -> secret = changeOne(secret, delivery.change());
                        default ->
                            eventId = new UUID(eventId.getMostSignificantBits(), eventId.getLeastSignificantBits() ^ 1);
                    }
                    assertThat(verifies(header, secret, eventId, timestamp, body))
                            .as("a change of "
                                    + switch (delivery.change() % 4) {
                                        case 0 -> "the body";
                                        case 1 -> "the instant";
                                        case 2 -> "the secret";
                                        default -> "the event";
                                    }
                                    + " fails the check")
                            .isFalse();
                });
    }

    @Test
    void aNewSecretIsThirtyTwoRandomBytes() {
        List<String> secrets = java.util.stream.IntStream.range(0, 200)
                .mapToObj(index -> WebhookSignatures.newSecret())
                .toList();
        assertThat(secrets)
                .doesNotHaveDuplicates()
                .allSatisfy(secret -> assertThat(secret).hasSize(43).matches("[A-Za-z0-9_-]{43}"));
    }

    /** The receiver's check, from the documentation: v1= and the HMAC-SHA256 of "id.timestamp.body" with the secret. */
    private static boolean verifies(String header, String secret, UUID eventId, long timestamp, String body)
            throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String expected = "v1="
                + HexFormat.of()
                        .formatHex(
                                mac.doFinal((eventId + "." + timestamp + "." + body).getBytes(StandardCharsets.UTF_8)));
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.US_ASCII), header.getBytes(StandardCharsets.US_ASCII));
    }

    private static String changeOne(String text, int seed) {
        if (text.isEmpty()) {
            return "x";
        }
        int at = Math.floorMod(seed, text.length());
        char replaced = text.charAt(at) == 'a' ? 'b' : 'a';
        return text.substring(0, at) + replaced + text.substring(at + 1);
    }

    private static Delivery delivery(SplittableRandom random) {
        StringBuilder body =
                new StringBuilder("{\"id\":\"").append(UUID.randomUUID()).append("\",\"data\":{\"note\":\"");
        for (int length = random.nextInt(200); length > 0; length--) {
            body.append(Property.pick(random, List.of("a", "ñ", "\\\"", " ", "€", "🙂", "<", "&", "7")));
        }
        body.append("\"}}");
        return new Delivery(
                random.nextBoolean() ? WebhookSignatures.newSecret() : "s" + random.nextLong(),
                new UUID(random.nextLong(), random.nextLong()),
                1_700_000_000L + random.nextLong(400_000_000L),
                body.toString(),
                random.nextInt(Integer.MAX_VALUE));
    }
}
