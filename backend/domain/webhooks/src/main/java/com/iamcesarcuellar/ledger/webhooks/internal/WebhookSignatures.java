package com.iamcesarcuellar.ledger.webhooks.internal;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * How deliveries are signed (ADR 81): HMAC-SHA256, with the destination's secret as the key (its UTF-8 bytes), over the
 * event's identifier, the attempt's instant in Unix seconds and the body, joined by dots. The headers carry the three
 * (Ledger-Event-Id, Ledger-Timestamp) and the signature, {@code v1=} and the lowercase hexadecimal of the HMAC
 * (Ledger-Signature). docs/events/webhooks.md shows how a receiver checks it.
 */
public final class WebhookSignatures {

    public static final String EVENT_ID_HEADER = "Ledger-Event-Id";
    public static final String EVENT_TYPE_HEADER = "Ledger-Event-Type";
    public static final String TIMESTAMP_HEADER = "Ledger-Timestamp";
    public static final String SIGNATURE_HEADER = "Ledger-Signature";

    private static final SecureRandom RANDOM = new SecureRandom();

    private WebhookSignatures() {
    }

    /** A new secret: 32 random bytes in URL-safe Base64, 43 characters. */
    public static String newSecret() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** The value of the signature header for this event, instant and body. */
    public static String sign(String secret, UUID eventId, long timestamp, String body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            mac.update((eventId + "." + timestamp + ".").getBytes(StandardCharsets.UTF_8));
            return "v1=" + HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException("HMAC-SHA256 is always available", impossible);
        }
    }
}
