package com.iamcesarcuellar.ledger.tests.contracts;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.identity.security.SecurityProblemHandler;
import com.iamcesarcuellar.ledger.testing.ProblemsSeen;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;

/**
 * The problems' catalogue, docs/api/problems.md, and the code say the same (ADR 142): every type the code can answer is
 * documented there, and every type documented there is one the code answers. The code's types are the identifiers that
 * the problem classes name and the ones written where a problem is built. That each type is provoked by the tests is
 * counted by the runs themselves (make test, make test-stack).
 */
@Tag("unit")
class ProblemCatalogTest {

    // Read from the sources as text, whatever the line breaks the formatter puts between their parts.
    private static final Pattern CONSTANT =
            Pattern.compile("static\\s+final\\s+String\\s+[A-Z_]+\\s*=\\s*\"([a-z0-9]+(?:-[a-z0-9]+)+)\"\\s*;");
    private static final Pattern BUILT = Pattern.compile(
            "(?:new\\s+ApiProblem\\(\\s*HttpStatus\\.[A-Z_]+\\s*,|problem\\(\\s*HttpStatus\\.[A-Z_]+\\s*,)\\s*\"([a-z0-9]+(?:-[a-z0-9]+)+)\"");

    @Test
    void everyDocumentedProblemTypeIsInTheCodeAndEveryOneInTheCodeIsDocumented() throws IOException {
        Path sources = Path.of(System.getProperty("ledger.tests.sources", "/workspace"));
        Set<String> inCode = new TreeSet<>();
        try (Stream<Path> files = Files.walk(sources)) {
            for (Path file : files.filter(path ->
                            path.toString().endsWith(".java") && path.toString().contains("/src/main/"))
                    .toList()) {
                String name = file.getFileName().toString();
                String text = Files.readString(file, StandardCharsets.UTF_8);
                if (name.endsWith("Problems.java") || name.equals("ProblemTypes.java")) {
                    Matcher constant = CONSTANT.matcher(text);
                    while (constant.find()) {
                        inCode.add(constant.group(1));
                    }
                }
                Matcher built = BUILT.matcher(text);
                while (built.find()) {
                    inCode.add(built.group(1));
                }
            }
        }
        Set<String> documented = ProblemsSeen.documented();
        Set<String> undocumented = new TreeSet<>(inCode);
        undocumented.removeAll(documented);
        Set<String> notInCode = new TreeSet<>(documented);
        notInCode.removeAll(inCode);
        assertThat(undocumented)
                .as("problem types the code answers that docs/api/problems.md does not list")
                .isEmpty();
        assertThat(notInCode)
                .as("problem types docs/api/problems.md lists that the code never answers")
                .isEmpty();
        assertThat(ProblemsSeen.ONLY_IN_THE_STACK)
                .as("the types left to the stack's runs are documented")
                .isSubsetOf(documented);
        assertThat(ProblemsSeen.NO_REQUEST_REACHES.keySet())
                .as("the types no request reaches are documented")
                .isSubsetOf(documented);
    }

    /** The type no request reaches today is still answered as the catalogue says, should a request ever reach it. */
    @Test
    void anAccessRefusalOfTheSecurityFiltersIsAnsweredAsDocumented() {
        ResponseEntity<ProblemDetail> answer =
                new SecurityProblemHandler().denied(new AccessDeniedException("refused"));
        assertThat(answer.getStatusCode().value()).isEqualTo(403);
        assertThat(answer.getBody()).isNotNull();
        assertThat(String.valueOf(answer.getBody().getType())).endsWith("#access-denied");
    }
}
