package com.iamcesarcuellar.ledger.tests.contracts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.iamcesarcuellar.ledger.testing.EventSchemas;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The events' schemas as the tests read them (ADR 142): every schema of the repository loads from its file, with the
 * schemas it names, and none is read from the network; an event that does not follow its schema is refused with what it
 * lacks.
 */
@Tag("unit")
class EventSchemasTest {

    @Test
    void everySchemaOfTheRepositoryLoadsFromItsFile() throws IOException {
        List<String> names;
        try (Stream<Path> files = Files.list(EventSchemas.directory())) {
            names = files.map(file -> file.getFileName().toString())
                    .filter(name -> name.matches("[a-z_]+\\.[a-z_]+\\.v\\d+\\.json"))
                    .sorted()
                    .toList();
        }
        assertThat(names).as("the schemas of docs/events/schemas").isNotEmpty();
        for (String name : names) {
            assertThat(EventSchemas.schema(name)).as(name).isNotNull();
        }
    }

    @Test
    void anEventThatDoesNotFollowItsSchemaIsRefused() {
        assertThatThrownBy(() -> EventSchemas.require("{\"type\":\"movement.recorded\",\"schemaVersion\":1}"))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("does not follow its schema movement.recorded.v1.json");
    }
}
