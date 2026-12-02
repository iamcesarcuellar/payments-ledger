package com.iamcesarcuellar.ledger.webhooks.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.iamcesarcuellar.ledger.common.events.EventCatalog;
import com.iamcesarcuellar.ledger.common.idempotency.Idempotency;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyKey;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyScope;
import com.iamcesarcuellar.ledger.common.ids.ActorKind;
import com.iamcesarcuellar.ledger.common.ids.Actors;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.webhooks.DeliveryStatus;
import com.iamcesarcuellar.ledger.webhooks.EndpointStatus;
import com.iamcesarcuellar.ledger.webhooks.internal.Delivery;
import com.iamcesarcuellar.ledger.webhooks.internal.Delivery.Attempt;
import com.iamcesarcuellar.ledger.webhooks.internal.DeliveryService;
import com.iamcesarcuellar.ledger.webhooks.internal.DeliveryService.DeliveryDetail;
import com.iamcesarcuellar.ledger.webhooks.internal.DeliveryService.DeliveryPage;
import com.iamcesarcuellar.ledger.webhooks.internal.Endpoint;
import com.iamcesarcuellar.ledger.webhooks.internal.EndpointService;
import com.iamcesarcuellar.ledger.webhooks.internal.EndpointService.WithSecret;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.nio.ByteBuffer;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Webhook destinations of the active organization and their deliveries (ADR 81). Events are delivered at least once,
 * signed, and in no particular order: a receiver must be idempotent by the event's identifier. The secret of a
 * destination is in the one answer that created or rotated it; an idempotent replay of that answer leaves it out
 * (ADR 86). Every member reads destinations and deliveries; owners and admins change them and resend.
 */
@RestController
@RequestMapping("/api/v1/webhooks")
public class WebhookController {

    private static final int MAX_LIMIT = 200;

    /** A destination to create: where its events go, what it is for, and which types it takes. */
    public record CreateWebhookRequest(
            @NotNull String url,
            @NotNull String description,
            @NotNull List<String> eventTypes) {}

    /**
     * A webhook destination. {@code secret} is present only in the answer that created or rotated it: keep it, it is
     * never shown again. {@code disabledReason} is {@code by_member} or {@code consecutive_failures} when it is disabled.
     */
    public record WebhookResponse(
            UUID id,
            String url,
            String description,
            List<String> eventTypes,
            EndpointStatus status,
            String disabledReason,
            Instant statusChangedAt,
            UUID statusChangedBy,
            ActorKind statusChangedByKind,
            int consecutiveFailures,
            Instant secretRotatedAt,
            Instant createdAt,
            UUID createdBy,
            ActorKind createdByKind,
            @JsonInclude(JsonInclude.Include.NON_NULL) String secret) {

        static WebhookResponse of(Endpoint endpoint, String secret) {
            return new WebhookResponse(
                    endpoint.id(),
                    endpoint.url(),
                    endpoint.description(),
                    endpoint.eventTypes(),
                    endpoint.status(),
                    endpoint.disabledReason(),
                    endpoint.statusChangedAt(),
                    endpoint.statusChangedBy(),
                    Actors.kindOf(endpoint.statusChangedBy()),
                    endpoint.consecutiveFailures(),
                    endpoint.secretRotatedAt(),
                    endpoint.createdAt(),
                    endpoint.createdBy(),
                    Actors.kindOf(endpoint.createdBy()),
                    secret);
        }

        WebhookResponse withoutSecret() {
            return new WebhookResponse(
                    id,
                    url,
                    description,
                    eventTypes,
                    status,
                    disabledReason,
                    statusChangedAt,
                    statusChangedBy,
                    statusChangedByKind,
                    consecutiveFailures,
                    secretRotatedAt,
                    createdAt,
                    createdBy,
                    createdByKind,
                    null);
        }
    }

    public record WebhookListResponse(List<WebhookResponse> items) {}

    /** A type of event a destination may take: its name, the version of its schema and its topic. */
    public record EventTypeResponse(String type, int version, String topic) {}

    public record EventTypeListResponse(List<EventTypeResponse> items) {}

    /** A delivery: one event to this destination, how many attempts it had and how it stands. */
    public record DeliveryResponse(
            UUID id,
            UUID eventId,
            String eventType,
            Instant eventOccurredAt,
            DeliveryStatus status,
            int attemptCount,
            Instant nextAttemptAt,
            Instant lastAttemptAt,
            Instant deliveredAt,
            Instant failedAt,
            Instant resendRequestedAt,
            Instant createdAt) {

        static DeliveryResponse of(Delivery delivery) {
            return new DeliveryResponse(
                    delivery.id(),
                    delivery.eventId(),
                    delivery.eventType(),
                    delivery.eventOccurredAt(),
                    delivery.status(),
                    delivery.attempts(),
                    delivery.nextAttemptAt(),
                    delivery.lastAttemptAt(),
                    delivery.deliveredAt(),
                    delivery.failedAt(),
                    delivery.resendRequestedAt(),
                    delivery.createdAt());
        }
    }

    public record DeliveryPageResponse(List<DeliveryResponse> items, String nextCursor) {}

    /**
     * An attempt: when it started, and its outcome: {@code delivered} or {@code http_error}, with the HTTP status answered
     * and how long it took; or {@code unreachable}, with neither, since an attempt that did not reach its destination
     * does not tell why, nor how long it waited (ADR 172).
     */
    public record AttemptResponse(
            int number,
            Instant startedAt,
            Integer durationMs,
            Integer statusCode,
            String outcome,
            String error,
            boolean manual) {

        static AttemptResponse of(Attempt attempt) {
            boolean answered = attempt.statusCode() != null;
            return new AttemptResponse(
                    attempt.number(),
                    attempt.startedAt(),
                    answered ? attempt.durationMs() : null,
                    attempt.statusCode(),
                    answered ? attempt.outcome() : "unreachable",
                    answered ? attempt.error() : null,
                    attempt.manual());
        }
    }

    /** A delivery with every attempt it had and the event it delivers, as it is sent. */
    public record DeliveryDetailResponse(DeliveryResponse delivery, List<AttemptResponse> attempts, JsonNode event) {}

    private final EndpointService endpoints;
    private final DeliveryService deliveries;
    private final Idempotency idempotency;
    private final JsonMapper mapper;

    public WebhookController(
            EndpointService endpoints, DeliveryService deliveries, Idempotency idempotency, JsonMapper mapper) {
        this.endpoints = endpoints;
        this.deliveries = deliveries;
        this.idempotency = idempotency;
        this.mapper = mapper;
    }

    @GetMapping
    @RequiresPermission(Permission.WEBHOOKS_VIEW)
    public WebhookListResponse list(ActiveOrganization active) {
        return new WebhookListResponse(endpoints.list(active).stream()
                .map(endpoint -> WebhookResponse.of(endpoint, null))
                .toList());
    }

    /** Creates a destination, active; 201 with its secret, shown this once. */
    @PostMapping
    @RequiresPermission(Permission.WEBHOOKS_MANAGE)
    public ResponseEntity<WebhookResponse> create(
            ActiveOrganization active, IdempotencyKey idempotencyKey, @RequestBody CreateWebhookRequest body) {
        return idempotency.execute(
                idempotencyKey,
                IdempotencyScope.organization(active.organizationId()),
                active.actorId(),
                () -> {
                    WithSecret created = endpoints.create(active, body.url(), body.description(), body.eventTypes());
                    return ResponseEntity.created(URI.create(
                                    "/api/v1/webhooks/" + created.endpoint().id()))
                            .body(WebhookResponse.of(created.endpoint(), created.secret()));
                },
                WebhookResponse::withoutSecret);
    }

    /** The types of event a destination may take: those of payments, their returns, refunds and payouts. */
    @GetMapping("/event-types")
    @RequiresPermission(Permission.WEBHOOKS_VIEW)
    public EventTypeListResponse eventTypes(ActiveOrganization active) {
        active.require(Permission.WEBHOOKS_VIEW);
        return new EventTypeListResponse(EventCatalog.offeredToWebhooks().stream()
                .map(type -> new EventTypeResponse(
                        type.name(), type.version(), type.topic().name()))
                .toList());
    }

    @GetMapping("/{webhookId}")
    @RequiresPermission(Permission.WEBHOOKS_VIEW)
    public WebhookResponse get(ActiveOrganization active, @PathVariable UUID webhookId) {
        return WebhookResponse.of(endpoints.get(active, webhookId), null);
    }

    /** Pauses an active destination: no new deliveries; those waiting stay until it is resumed. */
    @PostMapping("/{webhookId}/pause")
    @RequiresPermission(Permission.WEBHOOKS_MANAGE)
    public WebhookResponse pause(ActiveOrganization active, @PathVariable UUID webhookId) {
        return WebhookResponse.of(endpoints.pause(active, webhookId), null);
    }

    /** Resumes a paused or disabled destination. */
    @PostMapping("/{webhookId}/resume")
    @RequiresPermission(Permission.WEBHOOKS_MANAGE)
    public WebhookResponse resume(ActiveOrganization active, @PathVariable UUID webhookId) {
        return WebhookResponse.of(endpoints.resume(active, webhookId), null);
    }

    /** Disables a destination: no new deliveries; those waiting end failed. */
    @PostMapping("/{webhookId}/disable")
    @RequiresPermission(Permission.WEBHOOKS_MANAGE)
    public WebhookResponse disable(ActiveOrganization active, @PathVariable UUID webhookId) {
        return WebhookResponse.of(endpoints.disable(active, webhookId), null);
    }

    /** Rotates the secret: the answer carries the new one, shown this once; the old one stops signing at once. */
    @PostMapping("/{webhookId}/secret")
    @RequiresPermission(Permission.WEBHOOKS_MANAGE)
    public ResponseEntity<WebhookResponse> rotate(
            ActiveOrganization active, IdempotencyKey idempotencyKey, @PathVariable UUID webhookId) {
        return idempotency.execute(
                idempotencyKey,
                IdempotencyScope.organization(active.organizationId()),
                active.actorId(),
                () -> {
                    WithSecret rotated = endpoints.rotate(active, webhookId);
                    return ResponseEntity.ok(WebhookResponse.of(rotated.endpoint(), rotated.secret()));
                },
                WebhookResponse::withoutSecret);
    }

    /** The destination's deliveries, newest first, paged by cursor; {@code status} filters by pending, delivered or failed. */
    @GetMapping("/{webhookId}/deliveries")
    @RequiresPermission(Permission.WEBHOOKS_VIEW)
    public DeliveryPageResponse deliveries(
            ActiveOrganization active,
            @PathVariable UUID webhookId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "50") int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw CommonProblems.invalidParameter("limit", "The limit must be between 1 and " + MAX_LIMIT + ".");
        }
        DeliveryPage page = deliveries.list(active, webhookId, status(status), decode(cursor), limit);
        return new DeliveryPageResponse(
                page.items().stream().map(DeliveryResponse::of).toList(), encode(page.nextAfter()));
    }

    @GetMapping("/{webhookId}/deliveries/{deliveryId}")
    @RequiresPermission(Permission.WEBHOOKS_VIEW)
    public DeliveryDetailResponse delivery(
            ActiveOrganization active, @PathVariable UUID webhookId, @PathVariable UUID deliveryId) {
        return detail(deliveries.get(active, webhookId, deliveryId));
    }

    /** Asks for one attempt now; 202 with the delivery, pending until the sender takes it. */
    @PostMapping("/{webhookId}/deliveries/{deliveryId}/resend")
    @RequiresPermission(Permission.WEBHOOKS_MANAGE)
    public ResponseEntity<DeliveryDetailResponse> resend(
            ActiveOrganization active,
            IdempotencyKey idempotencyKey,
            @PathVariable UUID webhookId,
            @PathVariable UUID deliveryId) {
        return idempotency.execute(
                idempotencyKey,
                IdempotencyScope.organization(active.organizationId()),
                active.actorId(),
                () -> ResponseEntity.status(HttpStatus.ACCEPTED)
                        .body(detail(deliveries.resend(active, webhookId, deliveryId))));
    }

    private DeliveryDetailResponse detail(DeliveryDetail detail) {
        return new DeliveryDetailResponse(
                DeliveryResponse.of(detail.delivery()),
                detail.attempts().stream().map(AttemptResponse::of).toList(),
                mapper.readTree(detail.delivery().message()));
    }

    private static DeliveryStatus status(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return DeliveryStatus.fromCode(value.strip());
        } catch (IllegalArgumentException unknown) {
            throw CommonProblems.invalidParameter("status", "The value of status is not one of the documented codes.");
        }
    }

    private static String encode(UUID after) {
        if (after == null) {
            return null;
        }
        ByteBuffer bytes = ByteBuffer.allocate(16);
        bytes.putLong(after.getMostSignificantBits()).putLong(after.getLeastSignificantBits());
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.array());
    }

    private static UUID decode(String cursor) {
        if (cursor == null || cursor.isBlank()) {
            return null;
        }
        byte[] bytes;
        try {
            bytes = Base64.getUrlDecoder().decode(cursor.strip());
        } catch (IllegalArgumentException malformed) {
            bytes = new byte[0];
        }
        if (bytes.length != 16) {
            throw CommonProblems.invalidParameter(
                    "cursor", "The cursor is not valid: pass the nextCursor of a previous page.");
        }
        ByteBuffer buffer = ByteBuffer.wrap(bytes);
        return new UUID(buffer.getLong(), buffer.getLong());
    }
}
