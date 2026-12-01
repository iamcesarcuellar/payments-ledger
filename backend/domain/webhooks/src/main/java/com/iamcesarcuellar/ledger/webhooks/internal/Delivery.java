package com.iamcesarcuellar.ledger.webhooks.internal;

import com.iamcesarcuellar.ledger.webhooks.DeliveryStatus;
import java.time.Instant;
import java.util.UUID;

/**
 * One event to one destination. {@code message} is the event as it was published, sent as the body of every attempt;
 * {@code resendRequestedAt} is set while an attempt asked for by hand waits for the sender.
 */
public record Delivery(
        UUID id,
        UUID organizationId,
        UUID endpointId,
        UUID eventId,
        String eventType,
        Instant eventOccurredAt,
        String message,
        String traceparent,
        DeliveryStatus status,
        int attempts,
        Instant nextAttemptAt,
        Instant lastAttemptAt,
        Instant deliveredAt,
        Instant failedAt,
        Instant resendRequestedAt,
        UUID resendRequestedBy,
        Instant createdAt) {

    /** One attempt of a delivery, as it ended. */
    public record Attempt(
            int number,
            Instant startedAt,
            int durationMs,
            Integer statusCode,
            String outcome,
            String error,
            boolean manual) {}
}
