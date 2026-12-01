package com.iamcesarcuellar.ledger.tests.contracts;

import com.iamcesarcuellar.ledger.testing.Api;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Writes the OpenAPI document the API serves into the tests' output, with its members in the order of their names and
 * two spaces of indentation, so that its changes read well in a diff; make openapi copies it to docs/api/openapi.json
 * (ADR 142). Not a test: make openapi runs it alone, against an API of its own.
 */
@Tag("openapi")
class OpenApiDocumentWriter {

    private static final JsonMapper PRETTY =
            JsonMapper.builder().enable(SerializationFeature.INDENT_OUTPUT).build();

    @Test
    void writeTheDocumentTheApiServes() throws IOException {
        JsonNode served = Api.anonymous().get("/api/v1/openapi").expect(200).json();
        Path target = Path.of("target", "openapi.json");
        Files.writeString(target, PRETTY.writeValueAsString(sorted(served)) + "\n", StandardCharsets.UTF_8);
    }

    /** The same document, every object's members in the order of their names; arrays keep their order. */
    static JsonNode sorted(JsonNode node) {
        if (node.isObject()) {
            List<String> names = new ArrayList<>(node.propertyNames());
            names.sort(String::compareTo);
            ObjectNode copy = PRETTY.createObjectNode();
            names.forEach(name -> copy.set(name, sorted(node.get(name))));
            return copy;
        }
        if (node.isArray()) {
            var copy = PRETTY.createArrayNode();
            node.forEach(item -> copy.add(sorted(item)));
            return copy;
        }
        return node;
    }
}
