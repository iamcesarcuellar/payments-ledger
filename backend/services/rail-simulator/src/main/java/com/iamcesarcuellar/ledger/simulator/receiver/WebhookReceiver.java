package com.iamcesarcuellar.ledger.simulator.receiver;

import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import com.iamcesarcuellar.ledger.common.secrets.SecretBox;
import com.iamcesarcuellar.ledger.simulator.SimulatorSecrets;
import com.iamcesarcuellar.ledger.simulator.receiver.ReceiverRepository.Received;
import com.iamcesarcuellar.ledger.simulator.receiver.ReceiverRepository.Receiver;
import com.iamcesarcuellar.ledger.simulator.receiver.ReceiverRepository.Taken;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * The simulator's webhook test receiver (ADR 82): it receives a delivery as a destination of the ledger would, verifies
 * its signature the way docs/events/webhooks.md tells a receiver to (the HMAC-SHA256 of the event's identifier, the
 * timestamp and the raw body, compared in constant time, and a timestamp within five minutes), keeps what it received and
 * answers. Its two faults: answer 500 to the next deliveries, and take longer than the ledger's time limit to answer.
 * An unknown receiver answers 404 and keeps nothing; a bad signature is kept and answered 401.
 */
@Service
public class WebhookReceiver {

    /** A receiver's name: 3 to 40 lowercase letters, digits or hyphens, starting and ending with a letter or a digit. */
    public static final Pattern NAME = Pattern.compile("[a-z0-9][a-z0-9-]{1,38}[a-z0-9]");

    private static final Duration WINDOW = Duration.ofMinutes(5);

    /** What a delivery is answered. */
    public record Answer(int status, String text) {}

    private final ReceiverRepository receivers;
    private final Clock clock;
    private final SecretBox box;

    public WebhookReceiver(ReceiverRepository receivers, Clock clock, SecretBox box) {
        this.receivers = receivers;
        this.clock = clock;
        this.box = box;
    }

    public Answer receive(
            String name, String eventId, String eventType, String timestamp, String signature, byte[] raw) {
        Receiver receiver = NAME.matcher(name).matches() ? receivers.find(name).orElse(null) : null;
        if (receiver == null) {
            return new Answer(404, "No receiver of that name");
        }
        Instant received = clock.instant();
        String body = new String(raw == null ? new byte[0] : raw, StandardCharsets.UTF_8);
        Boolean valid = receiver.secret() == null
                ? null
                : valid(
                        box.open(receiver.secret(), SimulatorSecrets.receiverSecret(name)),
                        eventId,
                        timestamp,
                        signature,
                        body,
                        received);
        Taken faults = receivers.take(name);
        long delayed = 0;
        if (faults.delaySeconds() > 0) {
            try {
                Thread.sleep(Duration.ofSeconds(faults.delaySeconds()));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            delayed = Duration.between(received, clock.instant()).toMillis();
        }
        int status;
        if (faults.fail()) {
            status = 500;
        } else if (eventId == null || timestamp == null || signature == null) {
            status = 400;
        } else if (!Boolean.TRUE.equals(valid)) {
            status = 401;
        } else {
            status = 200;
        }
        receivers.received(new Received(
                UUID.randomUUID(),
                name,
                shorten(eventId),
                shorten(eventType),
                shorten(timestamp),
                shorten(signature),
                valid,
                status,
                (int) Math.min(Integer.MAX_VALUE, delayed),
                received,
                body));
        return new Answer(
                status,
                switch (status) {
                    case 200 -> "Received";
                    case 400 -> "The signature headers are missing";
                    case 401 -> "The signature is not valid";
                    default -> "Failing on purpose (a fault of the simulator)";
                });
    }

    /** The signature is v1= and the hexadecimal HMAC-SHA256 over id, timestamp and body, signed within the window. */
    static boolean valid(String secret, String eventId, String timestamp, String signature, String body, Instant now) {
        if (eventId == null || timestamp == null || signature == null) {
            return false;
        }
        long seconds;
        try {
            seconds = Long.parseLong(timestamp.strip());
        } catch (NumberFormatException malformed) {
            return false;
        }
        if (Duration.between(Instant.ofEpochSecond(seconds), now).abs().compareTo(WINDOW) > 0) {
            return false;
        }
        String expected;
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            mac.update((eventId + "." + timestamp.strip() + ".").getBytes(StandardCharsets.UTF_8));
            expected = "v1=" + HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8), signature.strip().getBytes(StandardCharsets.UTF_8));
    }

    public static ApiProblem receiverNotFound() {
        return new ApiProblem(
                HttpStatus.NOT_FOUND,
                "webhook-receiver-not-found",
                "Webhook receiver not found",
                "The simulator has no webhook receiver of that name: give it a secret first, which creates it.");
    }

    private static String shorten(String value) {
        return value == null || value.length() <= 300 ? value : value.substring(0, 300);
    }
}
