package com.iamcesarcuellar.ledger.simulator.web;

import com.iamcesarcuellar.ledger.simulator.receiver.WebhookReceiver;
import com.iamcesarcuellar.ledger.simulator.receiver.WebhookReceiver.Answer;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * Where the ledger delivers webhooks to the simulator's test receivers: {@code POST /webhooks/<name>}, reached from inside
 * the stack (the panel's web server does not forward it). The answer depends on the signature and on the receiver's
 * faults; see {@link WebhookReceiver}.
 */
@RestController
public class ReceiverEndpoints {

    private final WebhookReceiver receiver;

    public ReceiverEndpoints(WebhookReceiver receiver) {
        this.receiver = receiver;
    }

    @PostMapping("/webhooks/{name}")
    public ResponseEntity<String> receive(
            @PathVariable String name,
            @RequestHeader(name = "Ledger-Event-Id", required = false) String eventId,
            @RequestHeader(name = "Ledger-Event-Type", required = false) String eventType,
            @RequestHeader(name = "Ledger-Timestamp", required = false) String timestamp,
            @RequestHeader(name = "Ledger-Signature", required = false) String signature,
            @RequestBody(required = false) byte[] body) {
        Answer answer = receiver.receive(name, eventId, eventType, timestamp, signature, body);
        return ResponseEntity.status(answer.status())
                .contentType(MediaType.TEXT_PLAIN)
                .body(answer.text());
    }
}
