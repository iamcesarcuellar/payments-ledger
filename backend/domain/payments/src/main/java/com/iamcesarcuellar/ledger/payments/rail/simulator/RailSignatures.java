package com.iamcesarcuellar.ledger.payments.rail.simulator;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * The signatures of every message between the rail and the ledger (ADR 42, 174). Each participant shares one key
 * with the rail, its own: made by the ledger when it enrolls and sent to the rail once, with the enrollment. A
 * request is signed over the participant, the signing instant (Unix seconds), the method, the path and the SHA-256
 * of the body; an answer over the participant, its own instant, the HTTP status, the signature of the request it
 * answers and the SHA-256 of its body. A message is accepted only with a valid signature and an instant within the
 * window of now, so a captured message cannot be played again later; a repetition inside the window is handled as
 * the same message (ADR 36). A message of a participant whose key the ledger does not keep is refused.
 */
public final class RailSignatures {

    public static final String PARTICIPANT_HEADER = "Rail-Participant";
    public static final String TIMESTAMP_HEADER = "Rail-Timestamp";
    public static final String SIGNATURE_HEADER = "Rail-Signature";
    private static final String VERSION = "v1=";
    private static final int KEY_BYTES = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    /** The three headers of a signed message. */
    public record Signature(String participant, String timestamp, String value) {}

    /** Where the key a participant shares with the rail is kept; empty for a participant the ledger does not know. */
    @FunctionalInterface
    public interface ParticipantKeys {
        Optional<byte[]> keyOf(String participant);
    }

    private final ParticipantKeys keys;
    private final Duration window;
    private final Clock clock;

    public RailSignatures(ParticipantKeys keys, Duration window, Clock clock) {
        this.keys = keys;
        this.window = window;
        this.clock = clock;
    }

    /** A new key for a participant: 32 random bytes, in URL-safe Base64 without padding. */
    public static String newKey() {
        byte[] key = new byte[KEY_BYTES];
        RANDOM.nextBytes(key);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(key);
    }

    /**
     * The key of a participant enrolled before each one had a key of its own: HMAC-SHA256 of the old signing root and
     * its identifier (ADR 42), written as {@link #newKey()} writes one. Only the migration that keeps those keys uses it.
     */
    public static String derivedKey(String root, String participant) {
        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(hmac(root.getBytes(StandardCharsets.UTF_8), "participant:" + participant));
    }

    /** The bytes of a key as {@link #newKey()} writes it; refuses anything else. */
    public static byte[] keyBytes(String key) {
        byte[] bytes;
        try {
            bytes = Base64.getUrlDecoder().decode(key == null ? "" : key);
        } catch (IllegalArgumentException malformed) {
            throw new IllegalStateException("A participant's key is not written in URL-safe Base64");
        }
        if (bytes.length != KEY_BYTES) {
            throw new IllegalStateException("A participant's key is not 32 bytes long");
        }
        return bytes;
    }

    public Signature signRequest(String participant, String method, String path, byte[] body) {
        String timestamp = Long.toString(clock.instant().getEpochSecond());
        return new Signature(
                participant, timestamp, sign(participant, requestBase(participant, timestamp, method, path, body)));
    }

    public Signature signResponse(String participant, int status, String requestSignature, byte[] body) {
        String timestamp = Long.toString(clock.instant().getEpochSecond());
        return new Signature(
                participant,
                timestamp,
                sign(participant, responseBase(participant, timestamp, status, requestSignature, body)));
    }

    public boolean verifyRequest(Signature signature, String method, String path, byte[] body) {
        return fresh(signature)
                && matches(signature, requestBase(signature.participant(), signature.timestamp(), method, path, body));
    }

    public boolean verifyResponse(Signature signature, int status, String requestSignature, byte[] body) {
        return fresh(signature)
                && matches(
                        signature,
                        responseBase(signature.participant(), signature.timestamp(), status, requestSignature, body));
    }

    private boolean fresh(Signature signature) {
        if (signature == null
                || signature.participant() == null
                || signature.timestamp() == null
                || signature.value() == null) {
            return false;
        }
        try {
            long signedAt = Long.parseLong(signature.timestamp());
            return Math.abs(clock.instant().getEpochSecond() - signedAt) <= window.toSeconds();
        } catch (NumberFormatException malformed) {
            return false;
        }
    }

    private boolean matches(Signature signature, String base) {
        Optional<byte[]> key = keys.keyOf(signature.participant());
        if (key.isEmpty()) {
            return false;
        }
        String expected = signWith(key.get(), base);
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.US_ASCII), signature.value().getBytes(StandardCharsets.US_ASCII));
    }

    private String sign(String participant, String base) {
        return signWith(
                keys.keyOf(participant)
                        .orElseThrow(() ->
                                new IllegalStateException("No key is kept for the rail participant " + participant)),
                base);
    }

    private static String signWith(byte[] key, String base) {
        return VERSION + Base64.getUrlEncoder().withoutPadding().encodeToString(hmac(key, base));
    }

    private static String requestBase(String participant, String timestamp, String method, String path, byte[] body) {
        return String.join("\n", "rail-v1", participant, timestamp, method, path, digest(body));
    }

    private static String responseBase(
            String participant, String timestamp, int status, String requestSignature, byte[] body) {
        return String.join(
                "\n",
                "rail-v1-response",
                participant,
                timestamp,
                Integer.toString(status),
                requestSignature == null ? "" : requestSignature,
                digest(body));
    }

    static String digest(byte[] body) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(body == null ? new byte[0] : body));
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static byte[] hmac(byte[] key, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
