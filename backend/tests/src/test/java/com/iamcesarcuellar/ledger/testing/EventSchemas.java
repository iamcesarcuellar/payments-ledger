package com.iamcesarcuellar.ledger.testing;

import com.networknt.schema.Error;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.dialect.Dialects;
import com.networknt.schema.resource.ResourceLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import tools.jackson.databind.JsonNode;

/**
 * Every event the tests produce, checked against the JSON Schema of its type and version in the repository
 * (docs/events/schemas, ADR 80 and 142): the schemas name each other by their published address, which is read here
 * from the repository's files, never from the network. A schema that is missing for a type and version is a failure,
 * like an event that does not follow its schema. How many events each type had checked goes into the run's summary.
 */
public final class EventSchemas {

    /** The address every schema's identifier starts with. */
    public static final String PUBLISHED =
            "https://github.com/iamcesarcuellar/payments-ledger/blob/main/docs/events/schemas/";

    private static final Map<String, AtomicLong> CHECKED = new ConcurrentHashMap<>();
    private static final Map<String, Schema> SCHEMAS = new ConcurrentHashMap<>();
    private static volatile SchemaRegistry registry;

    private EventSchemas() {}

    /** The directory of the schemas in this run: the repository's docs, mounted read-only into the tests' runner. */
    public static Path directory() {
        return Path.of(System.getProperty("ledger.tests.docs", "/docs"), "events", "schemas");
    }

    /** Checks one event, as the outbox or a topic holds it, and fails with every error its schema finds. */
    public static void require(String message) {
        JsonNode event = Api.JSON.readTree(message);
        String type = event.path("type").asString("");
        int version = event.path("schemaVersion").asInt(0);
        String name = type + ".v" + version + ".json";
        Path file = directory().resolve(name);
        if (!Files.isRegularFile(file)) {
            throw new AssertionError("An event of type " + type + " version " + version + " has no schema " + name
                    + " in docs/events/schemas: " + message);
        }
        List<Error> errors = schema(name).validate(event);
        if (!errors.isEmpty()) {
            throw new AssertionError("An event does not follow its schema " + name + ": "
                    + errors.stream()
                            .map(error -> error.getInstanceLocation() + " " + error.getMessage())
                            .toList() + " in " + message);
        }
        CHECKED.computeIfAbsent(type + " v" + version, key -> new AtomicLong()).incrementAndGet();
    }

    /** How many events of each type and version were checked, by name. */
    public static Map<String, Long> checked() {
        Map<String, Long> counts = new TreeMap<>();
        CHECKED.forEach((type, count) -> counts.put(type, count.get()));
        return counts;
    }

    /** The schema of one type and version, by its file's name, loaded from the repository. */
    public static Schema schema(String name) {
        return SCHEMAS.computeIfAbsent(name, missing -> registry().getSchema(SchemaLocation.of(PUBLISHED + missing)));
    }

    /**
     * The schemas' registry: a published address is read from the file of the same name in the repository's directory,
     * and any other address on the network is refused, except the dialect's own meta-schemas, which the library carries.
     */
    private static SchemaRegistry registry() {
        if (registry == null) {
            synchronized (EventSchemas.class) {
                if (registry == null) {
                    ResourceLoader repository = iri -> {
                        String address = iri.toString();
                        if (!address.startsWith(PUBLISHED)) {
                            return null;
                        }
                        Path file = directory().resolve(address.substring(PUBLISHED.length()));
                        return Files.isRegularFile(file) ? () -> Files.newInputStream(file) : null;
                    };
                    registry = SchemaRegistry.withDefaultDialect(
                            Dialects.getDraft202012(),
                            builder -> builder.schemaLoader(loader -> loader.resourceLoaders(
                                            loaders -> loaders.values(list -> list.addFirst(repository)))
                                    .block(iri -> iri.toString().startsWith("http")
                                            && !iri.toString().startsWith(PUBLISHED)
                                            && !iri.toString().startsWith("https://json-schema.org/"))));
                }
            }
        }
        return registry;
    }
}
