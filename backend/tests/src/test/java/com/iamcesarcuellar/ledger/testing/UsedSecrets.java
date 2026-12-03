package com.iamcesarcuellar.ledger.testing;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The secrets the tests send and receive against the stack under test, noted for the check of its services' logs that
 * follows the run (ADR 179): API tokens, passwords, session and CSRF cookies, the secrets an answer shows once, and a
 * document a test sends where no table keeps it. Each runner writes its own file in the run's marks, one value per line;
 * the check reads them and the script removes them. Against the tests' own application nothing is noted.
 */
public final class UsedSecrets {

    private static final Path FOLDER =
            System.getProperty("ledger.tests.api", "").isBlank()
                    ? null
                    : Path.of(System.getProperty("ledger.tests.marks", "target/stack"), "secrets");
    private static final Set<String> NOTED = ConcurrentHashMap.newKeySet();

    private UsedSecrets() {}

    /** Notes a value once; nothing for nothing, and nothing outside a run against the stack. */
    public static void note(String value) {
        if (FOLDER == null || value == null || value.isBlank() || !NOTED.add(value)) {
            return;
        }
        Path file = FOLDER.resolve("runner-" + ProcessHandle.current().pid() + ".txt");
        synchronized (UsedSecrets.class) {
            try {
                Files.createDirectories(FOLDER);
                Files.writeString(
                        file,
                        value.strip() + "\n",
                        StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE,
                        StandardOpenOption.APPEND);
            } catch (IOException failed) {
                throw new UncheckedIOException("The run's secrets could not be noted in " + file, failed);
            }
        }
    }
}
