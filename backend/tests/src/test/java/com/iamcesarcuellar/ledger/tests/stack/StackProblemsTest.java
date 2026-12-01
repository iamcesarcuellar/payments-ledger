package com.iamcesarcuellar.ledger.tests.stack;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.ProblemsSeen;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The problem types only the stack under test can provoke (ADR 142) were each provoked by one of its runs: the runs
 * before this one kept what they provoked among the marks, and this run adds its own.
 */
@Tag("stack-last")
class StackProblemsTest {

    @Test
    void everyProblemTypeOnlyTheStackProvokesWasProvoked() throws IOException {
        Path marks = Path.of(System.getProperty("ledger.tests.marks", "/workspace/tests/target/stack"));
        Set<String> seen = new TreeSet<>(ProblemsSeen.seen());
        try (Stream<Path> files = Files.list(marks)) {
            for (Path file : files.filter(path -> path.getFileName().toString().startsWith("problems-seen-"))
                    .toList()) {
                Files.readAllLines(file, StandardCharsets.UTF_8).stream()
                        .filter(line -> !line.isBlank())
                        .forEach(seen::add);
            }
        }
        Set<String> missing = new TreeSet<>(ProblemsSeen.ONLY_IN_THE_STACK);
        missing.removeAll(seen);
        assertThat(missing)
                .as("problem types only the stack provokes, never provoked by its runs")
                .isEmpty();
        assertThat(ProblemsSeen.documented()).as("each of them documented").containsAll(ProblemsSeen.ONLY_IN_THE_STACK);
    }
}
