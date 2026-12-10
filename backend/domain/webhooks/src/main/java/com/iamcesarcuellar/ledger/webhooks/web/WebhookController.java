package com.iamcesarcuellar.ledger.webhooks.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.iamcesarcuellar.ledger.common.events.EventCatalog;
import com.iamcesarcuellar.ledger.common.idempotency.Idempotency;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyKey;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyScope;
import com.iamcesarcuellar.ledger.common.ids.ActorKind;
import com.iamcesarcuellar.ledger.common.ids.Actors;
import com.iamcesarcuellar.ledger.common.problem.ApiProblems;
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
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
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
            @Schema(
                    description = "Where the deliveries go: an absolute `http` or `https` URL of at most 2000"
                            + " characters, with a host and without user information, a fragment or whitespace; the spaces"
                            + " around it are dropped. Its host must resolve, and only to public addresses, unless it is a"
                            + " receiver a local stack names.",
                    format = "uri",
                    maxLength = 2000)
            @NotNull
            String url,

            @Schema(
                    description = "What the destination is for: 1 to 200 characters once the spaces around it are"
                            + " dropped.",
                    minLength = 1,
                    maxLength = 200)
            @NotNull
            String description,

            @Schema(
                    description = "The types of event the destination takes: 1 to 64 named, each one that"
                            + " `GET /api/v1/webhooks/event-types` lists. The spaces around each are dropped, and a type"
                            + " named twice is kept once.")
            @NotNull
            List<String> eventTypes) {}

    /**
     * A webhook destination. {@code secret} is present only in the answer that created or rotated it: keep it, it is
     * never shown again. {@code disabledReason} is {@code by_member} or {@code consecutive_failures} when it is disabled.
     */
    public record WebhookResponse(
            @Schema(description = "The webhook destination's identifier.")
            UUID id,

            @Schema(description = "Where the deliveries go: an `http` or `https` URL.")
            String url,

            @Schema(description = "What the destination is for.")
            String description,

            @Schema(description = "The types of event the destination takes, in the order they were named.")
            List<String> eventTypes,

            @Schema(
                    description = "Where the destination stands. `active`: events of its types get a delivery to"
                            + " it, and its deliveries are sent; `paused`: events that arrive get no delivery to it, and its"
                            + " pending deliveries wait; `disabled`: events that arrive get no delivery to it, and its"
                            + " pending deliveries ended failed.")
            EndpointStatus status,

            @Schema(
                    description = "Who disabled the destination; null unless it is disabled. `by_member`:"
                            + " a member or an API token, by hand; `consecutive_failures`: the system, after"
                            + " 3 deliveries in a row failed (unless configured otherwise).",
                    allowableValues = {"by_member", "consecutive_failures"})
            String disabledReason,

            @Schema(
                    description =
                            "When the destination's status last changed; when it was created, if it never" + " has.")
            Instant statusChangedAt,

            @Schema(
                    description = "Who last changed its status: a member's or an API token's identifier, or the nil"
                            + " identifier when the system disabled it; its creator, if it never changed.")
            UUID statusChangedBy,

            @Schema(
                    description = "The kind of actor `statusChangedBy` is. `person`:"
                            + " a member signed in to the panel; `token`: an API token of the organization; `system`: the"
                            + " ledger itself.")
            ActorKind statusChangedByKind,

            @Schema(
                    description =
                            "How many of its deliveries failed in a row; back to 0 when one is delivered"
                                    + " or the destination is resumed. At 3, unless configured otherwise, the system disables it.")
            int consecutiveFailures,

            @Schema(description = "When its secret was last replaced; when the destination was created, if never.")
            Instant secretRotatedAt,

            @Schema(description = "When the webhook destination was created.")
            Instant createdAt,

            @Schema(description = "Who created the destination: a member's or an API token's identifier.")
            UUID createdBy,

            @Schema(
                    description = "The kind of actor `createdBy` is. `person`: a member signed in to the panel;"
                            + " `token`: an API token of the organization; `system`: the ledger itself.")
            ActorKind createdByKind,

            @Schema(
                    description = "The secret that signs its deliveries, 43 characters of URL-safe Base64. Only"
                            + " in the answer that created the destination or rotated its secret, and left out of"
                            + " every other answer, replays of those answers included.")
            @JsonInclude(JsonInclude.Include.NON_NULL)
            String secret) {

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

    public record WebhookListResponse(
            @Schema(description = "The organization's webhook destinations, newest first, without their secrets.")
            List<WebhookResponse> items) {}

    /** A type of event a destination may take: its name, the version of its schema and its topic. */
    public record EventTypeResponse(
            @Schema(description = "The event type's name, such as `payment.completed`.")
            String type,

            @Schema(description = "The version of its schema.")
            int version,

            @Schema(description = "The topic its events are published on, such as `ledger.payments.v1`.")
            String topic) {}

    public record EventTypeListResponse(
            @Schema(description = "The types of event webhooks offer.")
            List<EventTypeResponse> items) {}

    /** A delivery: one event to this destination, how many attempts it had and how it stands. */
    public record DeliveryResponse(
            @Schema(description = "The delivery's identifier.")
            UUID id,

            @Schema(
                    description = "The identifier of the event it carries, sent as `Ledger-Event-Id`: the envelope's"
                            + " `id`.")
            UUID eventId,

            @Schema(description = "The type of the event, sent as `Ledger-Event-Type`, such as `payment.completed`.")
            String eventType,

            @Schema(description = "When the event happened: the envelope's `occurredAt`.")
            Instant eventOccurredAt,

            @Schema(
                    description = "Where the delivery stands. `pending`: waiting for its next attempt; `delivered`:"
                            + " an attempt was answered with a 2xx status; `failed`: its attempts ran out, an attempt asked"
                            + " for by hand failed, or its destination was disabled while it waited.")
            DeliveryStatus status,

            @Schema(description = "How many attempts it had, those asked for by hand included.")
            int attemptCount,

            @Schema(description = "When the sender may take it next; null unless it is pending.")
            Instant nextAttemptAt,

            @Schema(description = "When its last attempt ended; null before the first.")
            Instant lastAttemptAt,

            @Schema(
                    description = "When an attempt last delivered it; null if none has. It stays when a later"
                            + " attempt fails.")
            Instant deliveredAt,

            @Schema(
                    description = "When it last ended failed; null if it never has. It stays when a later attempt"
                            + " delivers it.")
            Instant failedAt,

            @Schema(
                    description =
                            "When an attempt by hand was asked for, until that attempt is made; null" + " otherwise.")
            Instant resendRequestedAt,

            @Schema(description = "When the delivery was created.")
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

    public record DeliveryPageResponse(
            @Schema(description = "The page's deliveries, newest first.")
            List<DeliveryResponse> items,

            @Schema(description = "The cursor of the next page, passed back as `cursor`; null on the last page.")
            String nextCursor) {}

    /**
     * An attempt: when it started, and its outcome: {@code delivered} or {@code http_error}, with the HTTP status answered
     * and how long it took; or {@code unreachable}, with neither, since an attempt that did not reach its destination
     * does not tell why, nor how long it waited (ADR 172).
     */
    public record AttemptResponse(
            @Schema(description = "The attempt's number in its delivery, from 1.")
            int number,

            @Schema(description = "When the attempt started.")
            Instant startedAt,

            @Schema(description = "How long the attempt took, in milliseconds; null when it is `unreachable`.")
            Integer durationMs,

            @Schema(description = "The HTTP status the destination answered; null when it is `unreachable`.")
            Integer statusCode,

            @Schema(
                    description = "How the attempt ended. `delivered`: the destination answered with a 2xx status;"
                            + " `http_error`: it answered with another status; `unreachable`: no answer came, whatever the"
                            + " reason, and the attempt tells nothing more.",
                    allowableValues = {"delivered", "http_error", "unreachable"})
            String outcome,

            @Schema(
                    description = "What went wrong, in English, for `http_error`: the status the destination"
                            + " answered; null otherwise.")
            String error,

            @Schema(description = "Whether the attempt was asked for by hand, by a resend.")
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
    public record DeliveryDetailResponse(
            @Schema(description = "The delivery.") DeliveryResponse delivery,

            @Schema(description = "Every attempt the delivery had, oldest first.")
            List<AttemptResponse> attempts,

            @Schema(
                    description = "The event the delivery carries, its envelope as JSON: the content of the body"
                            + " each attempt sends, not its exact bytes, which the signature covers.")
            JsonNode event) {}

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

    @Operation(
            summary = "Lists the organization's webhook destinations",
            description = "Reads every webhook destination of the organization, newest first, whatever its status,"
                    + " without their secrets.")
    @ApiProblems({})
    @GetMapping
    @RequiresPermission(Permission.WEBHOOKS_VIEW)
    public WebhookListResponse list(ActiveOrganization active) {
        return new WebhookListResponse(endpoints.list(active).stream()
                .map(endpoint -> WebhookResponse.of(endpoint, null))
                .toList());
    }

    /** Creates a destination, active; 201 with its secret, shown this once. */
    @Operation(
            summary = "Creates a webhook destination",
            description = "Creates an active destination: from then on, each event of a type it takes gets one"
                    + " delivery to it while it is active, signed with its secret. Its host is checked again before"
                    + " each attempt, on the addresses it resolves to then. An event may reach it more than once,"
                    + " and events arrive in no particular order. Answers 201 with the destination and its secret,"
                    + " which no other answer shows, and its address in the `Location` header.")
    @ApiProblems({"webhook-url-invalid", "webhook-url-not-allowed", "webhook-event-type-not-offered"})
    @ApiResponse(
            responseCode = "201",
            description = "Created",
            useReturnTypeSchema = true,
            headers = @Header(name = "Location", description = "The path the created resource is read at."))
    @PostMapping
    @RequiresPermission(Permission.WEBHOOKS_MANAGE)
    public ResponseEntity<WebhookResponse> create(
            ActiveOrganization active, IdempotencyKey idempotencyKey, @Valid @RequestBody CreateWebhookRequest body) {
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

    /** The types of event a destination may take: those of payments, their returns, refunds, payouts and reconciliation. */
    @Operation(
            summary = "Lists the event types a webhook destination may take",
            description = "Reads the types of event that webhooks offer, each with the version of its schema and"
                    + " its topic: those of payments, their returns, refunds, payouts and reconciliation. Movements,"
                    + " holds and seals are not offered.")
    @ApiProblems({})
    @GetMapping("/event-types")
    @RequiresPermission(Permission.WEBHOOKS_VIEW)
    public EventTypeListResponse eventTypes(ActiveOrganization active) {
        active.require(Permission.WEBHOOKS_VIEW);
        return new EventTypeListResponse(EventCatalog.offeredToWebhooks().stream()
                .map(type -> new EventTypeResponse(
                        type.name(), type.version(), type.topic().name()))
                .toList());
    }

    @Operation(
            summary = "Gets a webhook destination",
            description = "Reads one webhook destination of the organization, without its secret.")
    @ApiProblems({"webhook-not-found"})
    @GetMapping("/{webhookId}")
    @RequiresPermission(Permission.WEBHOOKS_VIEW)
    public WebhookResponse get(
            ActiveOrganization active,
            @Parameter(description = "The webhook destination's identifier.") @PathVariable UUID webhookId) {
        return WebhookResponse.of(endpoints.get(active, webhookId), null);
    }

    /** Pauses an active destination: no new deliveries; those waiting stay until it is resumed. */
    @Operation(
            summary = "Pauses a webhook destination",
            description = "Pauses an active destination: events that arrive while it is paused get no delivery to"
                    + " it, and its pending deliveries wait, unsent, until it is resumed. Pausing a paused"
                    + " destination answers it as it is; a disabled one is not paused.")
    @ApiProblems({"webhook-not-found", "webhook-not-active"})
    @PostMapping("/{webhookId}/pause")
    @RequiresPermission(Permission.WEBHOOKS_MANAGE)
    public WebhookResponse pause(
            ActiveOrganization active,
            @Parameter(description = "The webhook destination's identifier.") @PathVariable UUID webhookId) {
        return WebhookResponse.of(endpoints.pause(active, webhookId), null);
    }

    /** Resumes a paused or disabled destination. */
    @Operation(
            summary = "Resumes a webhook destination",
            description = "Makes a paused or disabled destination active again, with its count of failed deliveries"
                    + " in a row back at zero: its pending deliveries go out when due, and events that arrived"
                    + " meanwhile get no delivery. Deliveries that ended failed when it was disabled go again only"
                    + " when resent by hand. Resuming an active destination answers it as it is.")
    @ApiProblems({"webhook-not-found"})
    @PostMapping("/{webhookId}/resume")
    @RequiresPermission(Permission.WEBHOOKS_MANAGE)
    public WebhookResponse resume(
            ActiveOrganization active,
            @Parameter(description = "The webhook destination's identifier.") @PathVariable UUID webhookId) {
        return WebhookResponse.of(endpoints.resume(active, webhookId), null);
    }

    /** Disables a destination: no new deliveries; those waiting end failed. */
    @Operation(
            summary = "Disables a webhook destination",
            description = "Disables a destination by hand: events that arrive while it is disabled get no delivery"
                    + " to it, and every pending delivery ends failed. Disabling a disabled destination answers it"
                    + " as it is.")
    @ApiProblems({"webhook-not-found"})
    @PostMapping("/{webhookId}/disable")
    @RequiresPermission(Permission.WEBHOOKS_MANAGE)
    public WebhookResponse disable(
            ActiveOrganization active,
            @Parameter(description = "The webhook destination's identifier.") @PathVariable UUID webhookId) {
        return WebhookResponse.of(endpoints.disable(active, webhookId), null);
    }

    /**
     * Rotates the secret: the answer carries the new one, shown this once; an attempt the sender took before may still go
     * out signed with the old one.
     */
    @Operation(
            summary = "Rotates the secret of a webhook destination",
            description = "Replaces the destination's secret with a new one at once: every attempt the sender takes"
                    + " from then on is signed with it, while one it took before may still go out signed with the old"
                    + " one. Answers with the destination and its new secret, which no other answer shows.")
    @ApiProblems({"webhook-not-found"})
    @PostMapping("/{webhookId}/secret")
    @RequiresPermission(Permission.WEBHOOKS_MANAGE)
    public ResponseEntity<WebhookResponse> rotate(
            ActiveOrganization active,
            IdempotencyKey idempotencyKey,
            @Parameter(description = "The webhook destination's identifier.") @PathVariable UUID webhookId) {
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
    @Operation(
            summary = "Lists the deliveries of a webhook destination",
            description = "Reads the destination's deliveries, newest first, each with its event's identifier and"
                    + " type, its count of attempts and where it stands. A delivery is one event to this"
                    + " destination, created once however often the event arrives.")
    @ApiProblems({"webhook-not-found"})
    @GetMapping("/{webhookId}/deliveries")
    @RequiresPermission(Permission.WEBHOOKS_VIEW)
    public DeliveryPageResponse deliveries(
            ActiveOrganization active,
            @Parameter(description = "The webhook destination's identifier.") @PathVariable UUID webhookId,
            @Parameter(
                            description =
                                    "Only the deliveries in this status. `pending`: waiting for its next attempt;"
                                            + " `delivered`: an attempt was answered with a 2xx status; `failed`: its attempts ran out, an"
                                            + " attempt asked for by hand failed, or its destination was disabled while it waited.",
                            schema =
                                    @Schema(
                                            type = "string",
                                            allowableValues = {"pending", "delivered", "failed"}))
                    @RequestParam(required = false)
                    String status,
            @Parameter(description = "The `nextCursor` of the previous page; left out for the first page.")
                    @RequestParam(required = false)
                    String cursor,
            @Parameter(description = "The page size, from 1 to 200; 50 when left out.")
                    @RequestParam(defaultValue = "50")
                    int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw CommonProblems.invalidParameter("limit", "The limit must be between 1 and " + MAX_LIMIT + ".");
        }
        DeliveryPage page = deliveries.list(active, webhookId, status(status), decode(cursor), limit);
        return new DeliveryPageResponse(
                page.items().stream().map(DeliveryResponse::of).toList(), encode(page.nextAfter()));
    }

    @Operation(
            summary = "Gets a delivery with its attempts and its event",
            description = "Reads one delivery of the destination with every attempt it had, oldest first, and the"
                    + " event it carries.")
    @ApiProblems({"webhook-not-found", "webhook-delivery-not-found"})
    @GetMapping("/{webhookId}/deliveries/{deliveryId}")
    @RequiresPermission(Permission.WEBHOOKS_VIEW)
    public DeliveryDetailResponse delivery(
            ActiveOrganization active,
            @Parameter(description = "The webhook destination's identifier.") @PathVariable UUID webhookId,
            @Parameter(description = "The delivery's identifier.") @PathVariable UUID deliveryId) {
        return detail(deliveries.get(active, webhookId, deliveryId));
    }

    /** Asks for one attempt now; 202 with the delivery, pending until the sender takes it. */
    @Operation(
            summary = "Resends a delivery by hand",
            description = "Makes the delivery pending again, whatever it became, for one attempt by hand as soon as"
                    + " the sender takes it. If that attempt fails, the delivery ends failed, with no retries, and"
                    + " counts as one more failure in a row of the destination. When an attempt is out at that"
                    + " moment, the one asked for follows it. Only an active destination's deliveries are resent."
                    + " Answers 202 with the delivery as it stands, its attempts and its event.")
    @ApiProblems({"webhook-not-found", "webhook-delivery-not-found", "webhook-not-active"})
    @ApiResponse(responseCode = "202", description = "Accepted", useReturnTypeSchema = true)
    @PostMapping("/{webhookId}/deliveries/{deliveryId}/resend")
    @RequiresPermission(Permission.WEBHOOKS_MANAGE)
    public ResponseEntity<DeliveryDetailResponse> resend(
            ActiveOrganization active,
            IdempotencyKey idempotencyKey,
            @Parameter(description = "The webhook destination's identifier.") @PathVariable UUID webhookId,
            @Parameter(description = "The delivery's identifier.") @PathVariable UUID deliveryId) {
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
