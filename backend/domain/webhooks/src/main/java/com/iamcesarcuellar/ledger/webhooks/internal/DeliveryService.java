package com.iamcesarcuellar.ledger.webhooks.internal;

import com.iamcesarcuellar.ledger.common.ids.Actors;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.webhooks.DeliveryStatus;
import com.iamcesarcuellar.ledger.webhooks.EndpointStatus;
import com.iamcesarcuellar.ledger.webhooks.WebhooksProblems;
import com.iamcesarcuellar.ledger.webhooks.internal.Delivery.Attempt;
import com.iamcesarcuellar.ledger.webhooks.internal.DeliveryRepository.Due;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deliveries of a destination (ADR 81): read by every member, resent by hand by owners and admins; and what the sender
 * records after each attempt, in a short transaction that locks the destination, then the delivery (ADR 84). A 2xx is
 * delivered; anything else, or no answer within the timeout, is a failed attempt, retried after a growing wait until
 * the attempts run out; then the delivery is failed, and a destination with that many failed deliveries in a row
 * ({@code ledger.webhooks.disable-after}) is disabled by the system, which says so. A resend by hand is one attempt now:
 * delivered, or failed again; asked for while an attempt is out, it comes right after that attempt.
 */
@Service
public class DeliveryService {

    private static final Logger log = LoggerFactory.getLogger(DeliveryService.class);

    /** A delivery with every attempt it had. */
    public record DeliveryDetail(Delivery delivery, List<Attempt> attempts) {}

    /** A page of deliveries and, when more remain, the identifier the next page starts after. */
    public record DeliveryPage(List<Delivery> items, UUID nextAfter) {}

    /** How an attempt ended. {@code statusCode} is empty when no answer came. */
    public record AttemptResult(Instant startedAt, Duration took, Integer statusCode, String outcome, String error) {

        boolean delivered() {
            return "delivered".equals(outcome);
        }
    }

    private final EndpointRepository endpoints;
    private final DeliveryRepository deliveries;
    private final WebhooksMetrics metrics;
    private final WebhooksProperties properties;
    private final Clock clock;

    public DeliveryService(
            EndpointRepository endpoints,
            DeliveryRepository deliveries,
            WebhooksMetrics metrics,
            WebhooksProperties properties,
            Clock clock) {
        this.endpoints = endpoints;
        this.deliveries = deliveries;
        this.metrics = metrics;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public DeliveryPage list(ActiveOrganization active, UUID endpointId, DeliveryStatus status, UUID after, int limit) {
        active.require(Permission.WEBHOOKS_VIEW);
        var _ = endpoints.find(active.organizationId(), endpointId).orElseThrow(WebhooksProblems::webhookNotFound);
        List<Delivery> rows = deliveries.page(active.organizationId(), endpointId, status, after, limit + 1);
        List<Delivery> items = rows.size() <= limit ? rows : List.copyOf(rows.subList(0, limit));
        return new DeliveryPage(
                items, rows.size() <= limit ? null : items.getLast().id());
    }

    @Transactional(readOnly = true)
    public DeliveryDetail get(ActiveOrganization active, UUID endpointId, UUID deliveryId) {
        active.require(Permission.WEBHOOKS_VIEW);
        var _ = endpoints.find(active.organizationId(), endpointId).orElseThrow(WebhooksProblems::webhookNotFound);
        Delivery delivery = deliveries
                .find(active.organizationId(), endpointId, deliveryId)
                .orElseThrow(WebhooksProblems::deliveryNotFound);
        return new DeliveryDetail(delivery, deliveries.attempts(deliveryId));
    }

    /** Asks for one attempt now, of an active destination's delivery, whatever it became. */
    @Transactional
    public DeliveryDetail resend(ActiveOrganization active, UUID endpointId, UUID deliveryId) {
        active.require(Permission.WEBHOOKS_MANAGE);
        Endpoint endpoint =
                endpoints.lock(active.organizationId(), endpointId).orElseThrow(WebhooksProblems::webhookNotFound);
        if (endpoint.status() != EndpointStatus.ACTIVE) {
            throw WebhooksProblems.webhookNotActive(endpointId, endpoint.status());
        }
        var _ = deliveries
                .find(active.organizationId(), endpointId, deliveryId)
                .orElseThrow(WebhooksProblems::deliveryNotFound);
        var _ = deliveries.lock(deliveryId).orElseThrow();
        deliveries.requestResend(deliveryId, active.actorId(), clock.instant().truncatedTo(ChronoUnit.MILLIS));
        Delivery resent =
                deliveries.find(active.organizationId(), endpointId, deliveryId).orElseThrow();
        return new DeliveryDetail(resent, deliveries.attempts(deliveryId));
    }

    /** Takes the deliveries whose attempt is due, for the sender: a short transaction of its own. */
    @Transactional
    public List<Due> takeDue(int limit) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        return deliveries.claimDue(now, now.plus(properties.lease()), limit);
    }

    /** Records how an attempt ended and what follows from it, in a short transaction of its own. */
    @Transactional
    public void recordAttempt(Due due, AttemptResult result) {
        Delivery taken = due.delivery();
        Endpoint endpoint =
                endpoints.lock(taken.organizationId(), taken.endpointId()).orElseThrow();
        Delivery delivery = deliveries.lock(taken.id()).orElseThrow();
        boolean manual = taken.resendRequestedAt() != null;
        int number = delivery.attempts() + 1;
        deliveries.recordAttempt(
                delivery.id(),
                new Attempt(
                        number,
                        result.startedAt(),
                        (int) Math.min(Integer.MAX_VALUE, result.took().toMillis()),
                        result.statusCode(),
                        result.outcome(),
                        shorten(result.error()),
                        manual));
        metrics.attempt(result.outcome(), manual);
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        if (delivery.status() == DeliveryStatus.PENDING
                && delivery.resendRequestedAt() != null
                && !delivery.resendRequestedAt().equals(taken.resendRequestedAt())) {
            // Someone asked for a resend while this attempt was out: the attempt is recorded as it ended, and the one
            // asked
            // for by hand follows it at once, whatever this one said and whether or not it was the last.
            deliveries.afterAttemptWithResendWaiting(delivery.id(), number, now, result.delivered());
            if (result.delivered()) {
                endpoints.delivered(endpoint.id());
            }
            return;
        }
        if (result.delivered()) {
            deliveries.afterAttempt(delivery.id(), DeliveryStatus.DELIVERED, number, now, null);
            endpoints.delivered(endpoint.id());
            metrics.delivery("delivered");
            metrics.timeToDeliver(Duration.between(delivery.createdAt(), now));
            return;
        }
        if (delivery.status() != DeliveryStatus.PENDING) {
            // Its destination was disabled while the attempt was out: the delivery stays as that left it.
            deliveries.afterAttempt(delivery.id(), delivery.status(), number, now, delivery.nextAttemptAt());
            return;
        }
        if (!manual && number < properties.maxAttempts()) {
            deliveries.afterAttempt(
                    delivery.id(), DeliveryStatus.PENDING, number, now, now.plus(properties.retryWait(number)));
            return;
        }
        deliveries.afterAttempt(delivery.id(), DeliveryStatus.FAILED, number, now, null);
        metrics.delivery("failed");
        int failures = endpoints.failedOnce(endpoint.id());
        if (failures >= properties.disableAfter() && endpoint.status() == EndpointStatus.ACTIVE) {
            endpoints.status(endpoint.id(), EndpointStatus.DISABLED, "consecutive_failures", now, Actors.SYSTEM);
            deliveries.failPending(endpoint.id(), now);
            metrics.disabled("consecutive_failures");
            log.warn(
                    "Webhook destination {} of organization {} disabled after {} failed deliveries in a row",
                    endpoint.id(),
                    endpoint.organizationId(),
                    failures);
        }
    }

    private static String shorten(String error) {
        return error == null || error.length() <= 300 ? error : error.substring(0, 300);
    }
}
