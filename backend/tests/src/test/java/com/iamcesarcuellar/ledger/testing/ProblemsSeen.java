package com.iamcesarcuellar.ledger.testing;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The problem types the tests provoked (ADR 142): every answer of the API or the simulator that is a problem is noted by
 * the identifier after the type's {@code #}. Every type documented in docs/api/problems.md must be provoked at least once
 * by the tests: by make test, except the types only the stack under test can provoke, which make test-stack provokes.
 */
public final class ProblemsSeen {

    /**
     * The documented types that need the stack under test: the simulator's own answers (it runs as a service of its own
     * there), the ledger's answers when the simulated rail or bank does not answer at all, and the answer to a sample
     * account of the demo data, which only a stack loads.
     */
    public static final Set<String> ONLY_IN_THE_STACK = Set.of(
            "bank-file-invalid",
            "bank-account-not-found",
            "bank-file-not-found",
            "bank-batch-not-found",
            "bank-fault-not-found",
            "bank-deposit-reference-reused",
            "bank-unavailable",
            "rail-file-not-found",
            "rail-mailbox-fault-not-found",
            "webhook-receiver-not-found",
            "rail-transfer-not-found",
            "rail-fault-not-found",
            "rail-participant-not-found",
            "rail-key-taken",
            "rail-key-not-resolved",
            "rail-end-to-end-id-reused",
            "rail-qr-code-invalid",
            "bank-file-conflict",
            "sample-account");

    /**
     * The documented types no request of today's configuration can provoke, each with why. They stay documented, and a
     * unit test checks that their answer is the documented one, so that a change that makes them reachable answers
     * them as the catalogue says.
     */
    public static final Map<String, String> NO_REQUEST_REACHES = Map.of(
            "access-denied",
            "The answer to an access refusal of the security filters (SecurityProblemHandler). No rule of the security "
                    + "configuration refuses an authenticated caller today: permissions are checked by the endpoints, "
                    + "which answer permission-denied, and an anonymous caller is answered authentication-required.");

    private static final Pattern ROW = Pattern.compile("^\\| \\[([a-z0-9]+(?:-[a-z0-9]+)*)\\]\\(#\\1\\) \\|");
    private static final Set<String> SEEN = ConcurrentHashMap.newKeySet();

    private ProblemsSeen() {}

    static void record(Api.Reply reply) {
        if (reply.status() >= 400 && reply.json() != null && reply.json().has("type")) {
            SEEN.add(reply.problem());
        }
    }

    /** The types provoked in this run, in order. */
    public static Set<String> seen() {
        return new TreeSet<>(SEEN);
    }

    /** The types the problems' catalogue lists, from its table. */
    public static Set<String> documented() {
        Path catalogue = Path.of(System.getProperty("ledger.tests.docs", "/docs"), "api", "problems.md");
        Set<String> types = new TreeSet<>();
        try {
            for (String line : Files.readAllLines(catalogue, StandardCharsets.UTF_8)) {
                Matcher row = ROW.matcher(line);
                if (row.find()) {
                    types.add(row.group(1));
                }
            }
        } catch (IOException unreadable) {
            throw new UncheckedIOException("The problems' catalogue cannot be read at " + catalogue, unreadable);
        }
        return types;
    }
}
