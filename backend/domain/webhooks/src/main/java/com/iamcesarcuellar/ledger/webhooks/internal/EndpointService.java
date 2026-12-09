package com.iamcesarcuellar.ledger.webhooks.internal;

import com.iamcesarcuellar.ledger.common.events.EventCatalog;
import com.iamcesarcuellar.ledger.common.events.EventCatalog.EventType;
import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.common.problem.InvalidField;
import com.iamcesarcuellar.ledger.common.secrets.SecretBox;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.webhooks.EndpointStatus;
import com.iamcesarcuellar.ledger.webhooks.WebhooksProblems;
import java.net.URI;
import java.net.URISyntaxException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Webhook destinations of the active organization (ADR 81). Every member sees them, never their secrets; owners and
 * admins create, pause, resume and disable them and rotate their secrets. A secret is shown once, in the answer that
 * created or rotated it; a rotation replaces it at once: every attempt the sender takes from then on is signed with the
 * new one, while one it took before may still go out signed with the old one. A
 * destination never points inside a network: {@link DestinationPolicy} refuses it, except the receivers a local stack
 * names (ADR 170).
 */
@Service
public class EndpointService {

    /** The most types of event one request may name. */
    static final int MAX_TYPES = 64;

    /** A destination with its secret, shown in the one answer that created or rotated it. */
    public record WithSecret(Endpoint endpoint, String secret) {}

    private final EndpointRepository endpoints;
    private final DeliveryRepository deliveries;
    private final WebhooksMetrics metrics;
    private final Clock clock;
    private final DestinationPolicy policy;
    private final SecretBox box;

    public EndpointService(
            EndpointRepository endpoints,
            DeliveryRepository deliveries,
            WebhooksMetrics metrics,
            Clock clock,
            DestinationPolicy policy,
            SecretBox box) {
        this.box = box;
        this.endpoints = endpoints;
        this.deliveries = deliveries;
        this.metrics = metrics;
        this.clock = clock;
        this.policy = policy;
    }

    @Transactional
    public WithSecret create(ActiveOrganization active, String url, String description, List<String> eventTypes) {
        active.require(Permission.WEBHOOKS_MANAGE);
        String address = url(url);
        String text = description(description);
        List<String> types = types(eventTypes);
        Instant now = now();
        UUID id = Ids.newId(now);
        String secret = WebhookSignatures.newSecret();
        Endpoint endpoint = new Endpoint(
                id,
                active.organizationId(),
                address,
                text,
                types,
                EndpointStatus.ACTIVE,
                null,
                now,
                active.actorId(),
                // Kept sealed (ADR 173); the answer shows it whole, once.
                box.seal(secret, EndpointRepository.place(id)),
                now,
                0,
                now,
                active.actorId());
        endpoints.insert(endpoint);
        return new WithSecret(endpoint, secret);
    }

    @Transactional(readOnly = true)
    public List<Endpoint> list(ActiveOrganization active) {
        active.require(Permission.WEBHOOKS_VIEW);
        return endpoints.list(active.organizationId());
    }

    @Transactional(readOnly = true)
    public Endpoint get(ActiveOrganization active, UUID endpointId) {
        active.require(Permission.WEBHOOKS_VIEW);
        return endpoints.find(active.organizationId(), endpointId).orElseThrow(WebhooksProblems::webhookNotFound);
    }

    /** Pauses an active destination: no new deliveries, and those waiting stay until it is resumed. */
    @Transactional
    public Endpoint pause(ActiveOrganization active, UUID endpointId) {
        active.require(Permission.WEBHOOKS_MANAGE);
        Endpoint endpoint = lock(active, endpointId);
        if (endpoint.status() == EndpointStatus.PAUSED) {
            return endpoint;
        }
        if (endpoint.status() != EndpointStatus.ACTIVE) {
            throw WebhooksProblems.webhookNotActive(endpointId, endpoint.status());
        }
        endpoints.status(endpointId, EndpointStatus.PAUSED, null, now(), active.actorId());
        return reread(active, endpointId);
    }

    /** Resumes a paused or disabled destination; its count of failed deliveries in a row starts again. */
    @Transactional
    public Endpoint resume(ActiveOrganization active, UUID endpointId) {
        active.require(Permission.WEBHOOKS_MANAGE);
        Endpoint endpoint = lock(active, endpointId);
        if (endpoint.status() == EndpointStatus.ACTIVE) {
            return endpoint;
        }
        endpoints.status(endpointId, EndpointStatus.ACTIVE, null, now(), active.actorId());
        return reread(active, endpointId);
    }

    /** Disables a destination by hand: no new deliveries, and those waiting end failed. */
    @Transactional
    public Endpoint disable(ActiveOrganization active, UUID endpointId) {
        active.require(Permission.WEBHOOKS_MANAGE);
        Endpoint endpoint = lock(active, endpointId);
        if (endpoint.status() == EndpointStatus.DISABLED) {
            return endpoint;
        }
        Instant now = now();
        endpoints.status(endpointId, EndpointStatus.DISABLED, "by_member", now, active.actorId());
        deliveries.failPending(endpointId, now);
        metrics.disabled("by_member");
        return reread(active, endpointId);
    }

    /** A new secret, shown once in this answer; an attempt taken before may still go out signed with the old one. */
    @Transactional
    public WithSecret rotate(ActiveOrganization active, UUID endpointId) {
        active.require(Permission.WEBHOOKS_MANAGE);
        lock(active, endpointId);
        String secret = WebhookSignatures.newSecret();
        endpoints.rotate(endpointId, box.seal(secret, EndpointRepository.place(endpointId)), now());
        return new WithSecret(reread(active, endpointId), secret);
    }

    private Endpoint lock(ActiveOrganization active, UUID endpointId) {
        return endpoints.lock(active.organizationId(), endpointId).orElseThrow(WebhooksProblems::webhookNotFound);
    }

    private Endpoint reread(ActiveOrganization active, UUID endpointId) {
        return endpoints.find(active.organizationId(), endpointId).orElseThrow();
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MILLIS);
    }

    /**
     * An absolute http or https URL with a host, no user information and no fragment, of at most 2000 characters, whose
     * host resolves, and only outside the network (ADR 170).
     */
    private String url(String value) {
        String text = value == null ? "" : value.strip();
        if (text.isEmpty() || text.length() > 2000) {
            throw WebhooksProblems.urlInvalid();
        }
        URI uri;
        try {
            uri = new URI(text);
            String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            boolean web = scheme.equals("http") || scheme.equals("https");
            if (!web
                    || uri.getHost() == null
                    || uri.getHost().isBlank()
                    || uri.getRawUserInfo() != null
                    || uri.getRawFragment() != null
                    || text.chars().anyMatch(Character::isWhitespace)) {
                throw WebhooksProblems.urlInvalid();
            }
        } catch (URISyntaxException malformed) {
            throw WebhooksProblems.urlInvalid();
        }
        if (!policy.allows(uri)) {
            throw WebhooksProblems.urlNotAllowed();
        }
        return text;
    }

    private static String description(String value) {
        String text = value == null ? "" : value.strip();
        if (text.isEmpty() || text.length() > 200) {
            throw CommonProblems.invalidRequest(
                    List.of(new InvalidField("#/description", "Size", "A description has 1 to 200 characters.")));
        }
        return text;
    }

    /** One or more types, at most {@value #MAX_TYPES} named, each named once, all of them offered to webhooks. */
    private static List<String> types(List<String> eventTypes) {
        if (eventTypes == null || eventTypes.isEmpty()) {
            throw CommonProblems.invalidRequest(List.of(
                    new InvalidField("#/eventTypes", "Size", "A destination takes one or more types of event.")));
        }
        // A request's lists are capped (ADR 162): the refusal below names every type it did not know.
        if (eventTypes.size() > MAX_TYPES) {
            throw CommonProblems.invalidRequest(List.of(new InvalidField(
                    "#/eventTypes", "Size", "A destination takes at most " + MAX_TYPES + " types of event.")));
        }
        Set<String> named = new LinkedHashSet<>();
        List<String> refused = new ArrayList<>();
        for (String type : eventTypes) {
            String name = type == null ? "" : type.strip();
            if (EventCatalog.find(name).filter(EventType::offeredToWebhooks).isEmpty()) {
                refused.add(name);
            } else {
                named.add(name);
            }
        }
        if (!refused.isEmpty()) {
            throw WebhooksProblems.eventTypeNotOffered(refused);
        }
        return List.copyOf(named);
    }
}
