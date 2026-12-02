package com.iamcesarcuellar.ledger.simulator.messages;

import com.iamcesarcuellar.ledger.simulator.SimulatorProperties;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * The simulator's side of the signatures between the rail and its participants (ADR 42, 174). Each participant has
 * a key of its own, which its ledger made and gave the rail when it enrolled, so none can sign for another. A request
 * is signed over "rail-v1", the participant, the Unix second of signing, the method, the path and the SHA-256 of the
 * body; an answer over "rail-v1-response", the participant, its second, its HTTP status, the request's signature and
 * the SHA-256 of its body. Messages signed outside the window are refused, so none can be played again later, and so
 * are those of a participant without a key.
 */
@Component
public class Signatures {

    public static final String PARTICIPANT = "Rail-Participant";
    public static final String TIMESTAMP = "Rail-Timestamp";
    public static final String SIGNATURE = "Rail-Signature";

    /** The three headers of a signed message. */
    public record Signed(String participant, String timestamp, String signature) {}

    /** Where each participant's key is kept: empty for a participant the rail does not know, or one without a key. */
    @FunctionalInterface
    public interface Keys {
        Optional<byte[]> keyOf(String participant);
    }

    private final Keys keys;
    private final long windowSeconds;
    private final Clock clock;

    public Signatures(Keys keys, SimulatorProperties properties, Clock clock) {
        this.keys = keys;
        this.windowSeconds = properties.signatureWindow().toSeconds();
        this.clock = clock;
    }

    /**
     * The key of a participant enrolled before each one brought its own: HMAC-SHA256 of the old signing root and its
     * identifier (ADR 42), in URL-safe Base64 without padding. Only the migration that keeps those keys uses it.
     */
    public static String derivedKey(String root, String participant) {
        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(mac(root.getBytes(StandardCharsets.UTF_8), "participant:" + participant));
    }

    /** The 32 bytes of a key as a ledger sends it (URL-safe Base64 without padding), or empty for anything else. */
    public static Optional<byte[]> keyBytes(String key) {
        try {
            byte[] bytes = Base64.getUrlDecoder().decode(key == null ? "" : key);
            return bytes.length == 32 && key.matches("[A-Za-z0-9_-]{43}") ? Optional.of(bytes) : Optional.empty();
        } catch (IllegalArgumentException malformed) {
            return Optional.empty();
        }
    }

    public Signed request(String participant, String method, String path, byte[] body) {
        String second = Long.toString(clock.instant().getEpochSecond());
        return new Signed(
                participant,
                second,
                sign(participant, lines("rail-v1", participant, second, method, path, sha256(body))));
    }

    public Signed answer(String participant, int status, String requestSignature, byte[] body) {
        String second = Long.toString(clock.instant().getEpochSecond());
        return new Signed(
                participant,
                second,
                sign(
                        participant,
                        lines(
                                "rail-v1-response",
                                participant,
                                second,
                                Integer.toString(status),
                                requestSignature,
                                sha256(body))));
    }

    public boolean validRequest(Signed signed, String method, String path, byte[] body) {
        return recent(signed)
                && signedBy(
                        signed.participant(),
                        signed.signature(),
                        lines("rail-v1", signed.participant(), signed.timestamp(), method, path, sha256(body)));
    }

    public boolean validAnswer(Signed signed, int status, String requestSignature, byte[] body) {
        return recent(signed)
                && signedBy(
                        signed.participant(),
                        signed.signature(),
                        lines(
                                "rail-v1-response",
                                signed.participant(),
                                signed.timestamp(),
                                Integer.toString(status),
                                requestSignature,
                                sha256(body)));
    }

    private boolean recent(Signed signed) {
        if (signed == null
                || signed.participant() == null
                || signed.timestamp() == null
                || signed.signature() == null) {
            return false;
        }
        try {
            return Math.abs(clock.instant().getEpochSecond() - Long.parseLong(signed.timestamp())) <= windowSeconds;
        } catch (NumberFormatException malformed) {
            return false;
        }
    }

    private String sign(String participant, String base) {
        return signWith(
                keys.keyOf(participant)
                        .orElseThrow(() -> new IllegalStateException("The participant " + participant + " has no key")),
                base);
    }

    private static String signWith(byte[] key, String base) {
        return "v1=" + Base64.getUrlEncoder().withoutPadding().encodeToString(mac(key, base));
    }

    /** Whether the given signature is the participant's over this base; never for a participant without a key. */
    private boolean signedBy(String participant, String given, String base) {
        Optional<byte[]> key = keys.keyOf(participant);
        return key.isPresent() && equal(given, signWith(key.get(), base));
    }

    private static boolean equal(String given, String expected) {
        return MessageDigest.isEqual(
                given.getBytes(StandardCharsets.US_ASCII), expected.getBytes(StandardCharsets.US_ASCII));
    }

    private static String lines(String... parts) {
        StringBuilder text = new StringBuilder();
        for (int index = 0; index < parts.length; index++) {
            if (index > 0) {
                text.append('\n');
            }
            text.append(parts[index] == null ? "" : parts[index]);
        }
        return text.toString();
    }

    private static String sha256(byte[] body) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(body == null ? new byte[0] : body));
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static byte[] mac(byte[] key, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key, "HmacSHA256"));
            return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
