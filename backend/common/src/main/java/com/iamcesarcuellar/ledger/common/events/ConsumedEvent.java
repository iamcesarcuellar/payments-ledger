package com.iamcesarcuellar.ledger.common.events;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * An event as a consumer reads it from Kafka: the fields of its envelope, and the whole message as it was published
 * (webhooks deliver it as it is). The body is read into the type a consumer expects with {@link #data}.
 */
public record ConsumedEvent(
        UUID id,
        String type,
        int schemaVersion,
        Instant occurredAt,
        UUID organizationId,
        UUID key,
        String traceparent,
        String message,
        JsonNode tree) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Fields(
            UUID id,
            String type,
            Integer schemaVersion,
            Instant occurredAt,
            UUID organizationId,
            UUID key,
            String traceparent) {}

    /** Reads a published message; one without an identifier, a type, a version, an instant or an organization is refused. */
    public static ConsumedEvent parse(JsonMapper mapper, byte[] value) {
        if (value == null || value.length == 0) {
            throw new IllegalArgumentException("The message is empty");
        }
        String message = new String(value, StandardCharsets.UTF_8);
        JsonNode tree = mapper.readTree(message);
        Fields fields = mapper.treeToValue(tree, Fields.class);
        if (fields == null
                || fields.id() == null
                || fields.type() == null
                || fields.schemaVersion() == null
                || fields.occurredAt() == null
                || fields.organizationId() == null
                || fields.key() == null) {
            throw new IllegalArgumentException(
                    "The message is not an event of the catalogue: its envelope is incomplete");
        }
        return new ConsumedEvent(
                fields.id(),
                fields.type(),
                fields.schemaVersion(),
                fields.occurredAt(),
                fields.organizationId(),
                fields.key(),
                fields.traceparent(),
                message,
                tree);
    }

    /** The event's body, read into {@code type}; an event without one is refused. */
    public <T> T data(JsonMapper mapper, Class<T> type) {
        JsonNode data = tree.get("data");
        if (data == null || data.isNull()) {
            throw new IllegalArgumentException("Event " + id + " has no body");
        }
        return Objects.requireNonNull(mapper.treeToValue(data, type), "body");
    }
}
