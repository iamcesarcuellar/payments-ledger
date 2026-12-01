package com.iamcesarcuellar.ledger.webhooks.internal;

import com.iamcesarcuellar.ledger.common.events.ConsumedEvent;
import com.iamcesarcuellar.ledger.common.events.EventCatalog;
import com.iamcesarcuellar.ledger.common.events.EventCatalog.EventType;
import com.iamcesarcuellar.ledger.common.ids.Ids;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the webhooks consumer does with each event (ADR 81): one delivery for each active destination of the event's
 * organization that takes its type, created in the consumer's transaction together with the event's mark in the inbox.
 * A destination has one delivery per event whatever happens (a unique key), so an event that arrives twice, or is
 * reprocessed, creates nothing more. Events of types webhooks do not offer are ignored.
 */
@Component
public class WebhookIntake {

    private final EndpointRepository endpoints;
    private final DeliveryRepository deliveries;
    private final WebhooksMetrics metrics;
    private final Clock clock;

    public WebhookIntake(
            EndpointRepository endpoints, DeliveryRepository deliveries, WebhooksMetrics metrics, Clock clock) {
        this.endpoints = endpoints;
        this.deliveries = deliveries;
        this.metrics = metrics;
        this.clock = clock;
    }

    /** Whether webhooks may take events of this type. */
    public boolean takes(String type) {
        return EventCatalog.find(type).map(EventType::offeredToWebhooks).orElse(false);
    }

    /** Creates the event's deliveries in the caller's transaction; returns how many were new. */
    @Transactional(propagation = Propagation.MANDATORY)
    public int accept(ConsumedEvent event) {
        if (!takes(event.type())) {
            return 0;
        }
        int created = 0;
        for (UUID endpointId : endpoints.activeFor(event.organizationId(), event.type())) {
            Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
            boolean written = deliveries.insert(new Delivery(
                    Ids.newId(now),
                    event.organizationId(),
                    endpointId,
                    event.id(),
                    event.type(),
                    event.occurredAt(),
                    event.message(),
                    event.traceparent(),
                    null,
                    0,
                    now,
                    null,
                    null,
                    null,
                    null,
                    null,
                    now));
            if (written) {
                created++;
                metrics.delivery("created");
            }
        }
        return created;
    }
}
