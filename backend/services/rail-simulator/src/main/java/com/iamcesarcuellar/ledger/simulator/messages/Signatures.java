package com.iamcesarcuellar.ledger.simulator.messages;

import com.iamcesarcuellar.ledger.simulator.SimulatorProperties;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.Base64;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;

/**
 * The simulator's side of the signatures between the rail and its participants (ADR 42). Each participant's
 * secret is HMAC-SHA256 of the local signing root and its identifier, so every participant has its own and none
 * can sign for another. A request is signed over "rail-v1", the participant, the Unix second of signing, the
 * method, the path and the SHA-256 of the body; an answer over "rail-v1-response", the participant, its second,
 * its HTTP status, the request's signature and the SHA-256 of its body. Messages signed outside the window are
 * refused, so none can be played again later.
 */
@Component
public class Signatures {

    public static final String PARTICIPANT = "Rail-Participant";
    public static final String TIMESTAMP = "Rail-Timestamp";
    public static final String SIGNATURE = "Rail-Signature";

    /** The three headers of a signed message. */
    public record Signed(String participant, String timestamp, String signature) {}

    private final byte[] root;
    private final long windowSeconds;
    private final Clock clock;

    public Signatures(SimulatorProperties properties, Clock clock) {
        this.root = properties.signingSecret().getBytes(StandardCharsets.UTF_8);
        this.windowSeconds = properties.signatureWindow().toSeconds();
        this.clock = clock;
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
                && equal(
                        signed.signature(),
                        sign(
                                signed.participant(),
                                lines(
                                        "rail-v1",
                                        signed.participant(),
                                        signed.timestamp(),
                                        method,
                                        path,
                                        sha256(body))));
    }

    public boolean validAnswer(Signed signed, int status, String requestSignature, byte[] body) {
        return recent(signed)
                && equal(
                        signed.signature(),
                        sign(
                                signed.participant(),
                                lines(
                                        "rail-v1-response",
                                        signed.participant(),
                                        signed.timestamp(),
                                        Integer.toString(status),
                                        requestSignature,
                                        sha256(body))));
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
        byte[] secret = mac(root, "participant:" + participant);
        return "v1=" + Base64.getUrlEncoder().withoutPadding().encodeToString(mac(secret, base));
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
