package com.iamcesarcuellar.ledger.simulator.web;

import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.common.problem.InvalidField;
import com.iamcesarcuellar.ledger.common.secrets.SecretBox;
import com.iamcesarcuellar.ledger.simulator.SimulatorSecrets;
import com.iamcesarcuellar.ledger.simulator.receiver.ReceiverRepository;
import com.iamcesarcuellar.ledger.simulator.receiver.ReceiverRepository.Received;
import com.iamcesarcuellar.ledger.simulator.receiver.ReceiverRepository.Receiver;
import com.iamcesarcuellar.ledger.simulator.receiver.WebhookReceiver;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The webhook test receivers, on the simulator's own API (no authentication: a tool of the local stack, ADR 34, 82):
 * give a receiver the secret of a destination (which creates it), switch its two faults, and look at what it received
 * and whether each signature was valid. A receiver's secret is never shown back.
 */
@RestController
@RequestMapping("/api/v1/webhook-receivers")
public class ReceiverAdminController {

    private static final int MAX_LIMIT = 200;

    /** A receiver as the API shows it: {@code url} is the address to give the ledger as a destination's URL. */
    public record ReceiverView(
            String name,
            String url,
            boolean secretSet,
            Instant secretUpdatedAt,
            int failNext,
            int slowNext,
            int slowSeconds,
            long received,
            Instant createdAt) {}

    public record SecretRequest(String secret) {}

    /** The faults: answer 500 to the next {@code failNext}; take {@code slowSeconds} before answering the next {@code slowNext}. */
    public record FaultsRequest(Integer failNext, Integer slowNext, Integer slowSeconds) {}

    public record ReceivedView(
            UUID id,
            String receiver,
            String eventId,
            String eventType,
            String timestamp,
            String signature,
            Boolean signatureValid,
            int answeredStatus,
            int delayedMs,
            Instant receivedAt,
            String body) {}

    public record Items<T>(List<T> items) {}

    private final ReceiverRepository receivers;
    private final Clock clock;
    private final String baseUrl;
    private final SecretBox box;

    public ReceiverAdminController(
            ReceiverRepository receivers,
            Clock clock,
            @Value("${rail.webhook-receivers-url:http://simulator:8080/webhooks}") String baseUrl,
            SecretBox box) {
        this.box = box;
        this.receivers = receivers;
        this.clock = clock;
        this.baseUrl = baseUrl;
    }

    @GetMapping
    public Items<ReceiverView> list() {
        return new Items<>(receivers.all().stream().map(this::view).toList());
    }

    /** Creates the receiver with this secret, or replaces its secret. */
    @PutMapping("/{name}")
    public ReceiverView secret(@PathVariable String name, @RequestBody SecretRequest body) {
        if (!WebhookReceiver.NAME.matcher(name).matches()) {
            throw CommonProblems.invalidParameter(
                    "name",
                    "A receiver's name has 3 to 40 lowercase letters, digits or hyphens, and starts and ends with a letter or a digit.");
        }
        String secret =
                body == null || body.secret() == null ? "" : body.secret().strip();
        if (secret.length() < 16 || secret.length() > 200) {
            throw CommonProblems.invalidRequest(List.of(new InvalidField(
                    "#/secret",
                    "Size",
                    "A secret has 16 to 200 characters: paste the one the ledger showed for the destination.")));
        }
        // Kept sealed by the simulator (ADR 173), never shown back.
        receivers.secret(name, box.seal(secret, SimulatorSecrets.receiverSecret(name)), clock.instant());
        return view(receivers.find(name).orElseThrow());
    }

    @PutMapping("/{name}/faults")
    public ReceiverView faults(@PathVariable String name, @RequestBody FaultsRequest body) {
        Receiver current = receivers.find(name).orElseThrow(WebhookReceiver::receiverNotFound);
        int failNext = body == null || body.failNext() == null ? current.failNext() : body.failNext();
        int slowNext = body == null || body.slowNext() == null ? current.slowNext() : body.slowNext();
        int slowSeconds = body == null || body.slowSeconds() == null ? current.slowSeconds() : body.slowSeconds();
        if (failNext < 0
                || failNext > 1000
                || slowNext < 0
                || slowNext > 1000
                || slowSeconds < 1
                || slowSeconds > 120) {
            throw CommonProblems.invalidRequest(List.of(new InvalidField(
                    "#", "Faults", "failNext and slowNext go from 0 to 1000; slowSeconds from 1 to 120.")));
        }
        receivers.faults(name, failNext, slowNext, slowSeconds);
        return view(receivers.find(name).orElseThrow());
    }

    /** What was received, newest first, by one receiver or by all. */
    @GetMapping("/received")
    public Items<ReceivedView> received(
            @RequestParam(required = false) String receiver, @RequestParam(defaultValue = "50") int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw CommonProblems.invalidParameter("limit", "The limit must be between 1 and " + MAX_LIMIT + ".");
        }
        String name = receiver == null || receiver.isBlank() ? null : receiver.strip();
        return new Items<>(receivers.latest(name, limit).stream()
                .map(ReceiverAdminController::view)
                .toList());
    }

    private ReceiverView view(Receiver receiver) {
        return new ReceiverView(
                receiver.name(),
                baseUrl + "/" + receiver.name(),
                receiver.secret() != null,
                receiver.secretUpdatedAt(),
                receiver.failNext(),
                receiver.slowNext(),
                receiver.slowSeconds(),
                receiver.received(),
                receiver.createdAt());
    }

    private static ReceivedView view(Received received) {
        return new ReceivedView(
                received.id(),
                received.receiver(),
                received.eventId(),
                received.eventType(),
                received.timestamp(),
                received.signature(),
                received.signatureValid(),
                received.answeredStatus(),
                received.delayedMs(),
                received.receivedAt(),
                received.body());
    }
}
