package com.iamcesarcuellar.ledger.tests.contracts;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * The events' schemas of this branch against those published on main (ADR 142, docs/events/README.md): a version that
 * main has may only gain optional fields. Removing or renaming a field, changing its type, its values or its format,
 * making it required, closing a body to fields it does not name, or removing a type's version are incompatible, and need
 * a new version of the type. Descriptions and titles may change. make test-contracts extracts main's schemas first.
 */
@Tag("contracts")
class EventSchemaCompatibilityTest {

    private static final Set<String> WORDING = Set.of("description", "title", "$comment", "examples");

    @Test
    void everyPublishedVersionOfAnEventChangesOnlyCompatibly() throws IOException {
        Path base = Path.of(System.getProperty(
                "ledger.tests.contracts.base", "/workspace/tests/target/contracts/base/docs/events/schemas"));
        Assumptions.assumeTrue(Files.isDirectory(base), "main publishes no event schemas yet: nothing to compare");
        Path branch = Path.of(System.getProperty("ledger.tests.docs", "/docs"), "events", "schemas");
        List<String> incompatible = new ArrayList<>();
        try (Stream<Path> published = Files.list(base)) {
            for (Path file : published
                    .filter(path -> path.toString().endsWith(".json"))
                    .sorted()
                    .toList()) {
                Path now = branch.resolve(file.getFileName().toString());
                if (!Files.isRegularFile(now)) {
                    incompatible.add(file.getFileName() + " was removed: a published version stays");
                    continue;
                }
                compare(read(file), read(now), file.getFileName().toString(), incompatible);
            }
        }
        List<String> declared = declared(branch.getParent().resolve("declared-changes.txt"));
        List<String> undeclared = incompatible.stream()
                .filter(change -> declared.stream()
                        .noneMatch(prefix -> change.startsWith(prefix + "/")
                                || change.startsWith(prefix + ":")
                                || change.startsWith(prefix + " ")))
                .toList();
        assertThat(undeclared)
                .as("incompatible changes to published versions of events, not declared in "
                        + "docs/events/declared-changes.txt; publish a new version of the type instead")
                .isEmpty();
    }

    /**
     * The incompatible changes declared on purpose, each a path of a schema (its file and the pointer under it) that a
     * comment above it explains; every change under a declared path is accepted.
     */
    private static List<String> declared(Path file) throws IOException {
        if (!Files.isRegularFile(file)) {
            return List.of();
        }
        return Files.readAllLines(file, StandardCharsets.UTF_8).stream()
                .map(String::strip)
                .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                .toList();
    }

    /** Compares a published schema with this branch's, keyword by keyword, ignoring wording. */
    static void compare(JsonNode before, JsonNode after, String at, List<String> incompatible) {
        if (before.isObject() && after.isObject()) {
            Set<String> names = new TreeSet<>(before.propertyNames());
            names.addAll(after.propertyNames());
            for (String name : names) {
                if (WORDING.contains(name)) {
                    continue;
                }
                String where = at + "/" + name;
                JsonNode was = before.get(name);
                JsonNode is = after.get(name);
                if ("properties".equals(name) && was != null && is != null) {
                    properties(was, is, after.path("required"), where, incompatible);
                } else if ("required".equals(name)) {
                    Set<String> required = names(was);
                    Set<String> now = names(is);
                    if (!required.equals(now)) {
                        incompatible.add(where + ": the required fields changed from " + required + " to " + now);
                    }
                } else if (was == null) {
                    incompatible.add(where + " was added: it constrains what the version accepts");
                } else if (is == null) {
                    incompatible.add(where + " was removed: it changes what the version means");
                } else {
                    compare(was, is, where, incompatible);
                }
            }
        } else if (before.isArray() && after.isArray() && before.size() == after.size()) {
            for (int index = 0; index < before.size(); index++) {
                compare(before.get(index), after.get(index), at + "/" + index, incompatible);
            }
        } else if (!before.equals(after)) {
            incompatible.add(at + " changed from " + before + " to " + after);
        }
    }

    /** A body's fields: none may go; a new one may come only if it is optional. */
    private static void properties(
            JsonNode before, JsonNode after, JsonNode required, String at, List<String> incompatible) {
        Set<String> requiredNow = names(required);
        for (String field : before.propertyNames()) {
            if (!after.has(field)) {
                incompatible.add(at + "/" + field + " was removed or renamed");
            } else {
                compare(before.get(field), after.get(field), at + "/" + field, incompatible);
            }
        }
        for (String field : after.propertyNames()) {
            if (!before.has(field) && requiredNow.contains(field)) {
                incompatible.add(at + "/" + field + " was added as required: a new field is optional");
            }
        }
    }

    private static Set<String> names(JsonNode array) {
        Set<String> names = new TreeSet<>();
        if (array != null && array.isArray()) {
            array.forEach(item -> names.add(item.asString()));
        }
        return names;
    }

    private static JsonNode read(Path file) throws IOException {
        return Api.JSON.readTree(Files.readString(file, StandardCharsets.UTF_8));
    }
}
