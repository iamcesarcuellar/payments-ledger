package com.iamcesarcuellar.ledger.testing;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.platform.engine.TestExecutionResult;
import org.junit.platform.engine.TestTag;
import org.junit.platform.launcher.TestExecutionListener;
import org.junit.platform.launcher.TestIdentifier;
import org.junit.platform.launcher.TestPlan;

/**
 * The summary every make target prints at its end: how many tests ran and how they ended, by set; how many
 * properties and how many cases they generated; the concurrency scenarios with their threads, operations and rounds;
 * the guarantees tried; and the deadlocks the test database counted. It is written to
 * {@code tests/target/test-summary.txt}, which make prints whether the run passed or not.
 */
public class RunSummary implements TestExecutionListener {

    private static final List<String> SETS = List.of(
            "unit",
            "guarantees",
            "properties",
            "concurrency",
            "edge-cases",
            "security",
            "contracts",
            "iso20022",
            "stack",
            "stack-chaos",
            "stack-away",
            "stack-last");

    private final AtomicLong passed = new AtomicLong();
    private final AtomicLong failed = new AtomicLong();
    private final AtomicLong aborted = new AtomicLong();
    private final AtomicLong skipped = new AtomicLong();
    private final Map<String, AtomicLong> bySet = new ConcurrentHashMap<>();
    private final List<String> failures = java.util.Collections.synchronizedList(new ArrayList<>());

    @Override
    public void executionSkipped(TestIdentifier identifier, String reason) {
        if (identifier.isTest()) {
            skipped.incrementAndGet();
        }
    }

    @Override
    public void executionFinished(TestIdentifier identifier, TestExecutionResult result) {
        if (!identifier.isTest()) {
            if (result.getStatus() == TestExecutionResult.Status.FAILED) {
                failures.add(identifier.getDisplayName() + " (container)");
            }
            return;
        }
        switch (result.getStatus()) {
            case SUCCESSFUL -> passed.incrementAndGet();
            case ABORTED -> aborted.incrementAndGet();
            case FAILED -> {
                failed.incrementAndGet();
                failures.add(identifier.getLegacyReportingName());
            }
        }
        for (TestTag tag : identifier.getTags()) {
            if (SETS.contains(tag.getName())) {
                bySet.computeIfAbsent(tag.getName(), name -> new AtomicLong()).incrementAndGet();
            }
        }
    }

    @Override
    public void testPlanExecutionFinished(TestPlan plan) {
        TestApplication.close();
        List<String> lines = new ArrayList<>();
        long total = passed.get() + failed.get() + aborted.get();
        lines.add("payments-ledger tests: size " + TestRun.size().name().toLowerCase(java.util.Locale.ROOT) + ", seed "
                + TestRun.seed());
        StringBuilder sets = new StringBuilder();
        for (String set : SETS) {
            AtomicLong count = bySet.get(set);
            if (count != null) {
                sets.append(sets.isEmpty() ? "" : ", ").append(set).append(' ').append(count.get());
            }
        }
        lines.add(
                "  tests: " + total + " run, " + passed.get() + " passed, " + failed.get() + " failed, " + aborted.get()
                        + " aborted, " + skipped.get() + " skipped" + (sets.isEmpty() ? "" : " (" + sets + ")"));
        if (RunCounters.guaranteeCases() > 0 || RunCounters.tableCases() > 0) {
            lines.add("  guarantees: " + RunCounters.guaranteeCases() + " violations tried one by one, "
                    + RunCounters.tableCases() + " by table (required columns, primary keys, simple foreign keys)");
        }
        Map<String, RunCounters.PropertyCount> properties = RunCounters.properties();
        if (!properties.isEmpty()) {
            long cases = properties.values().stream()
                    .mapToLong(RunCounters.PropertyCount::cases)
                    .sum();
            long invalid = properties.values().stream()
                    .mapToLong(RunCounters.PropertyCount::invalid)
                    .sum();
            lines.add("  properties: " + properties.size() + " properties, " + cases + " cases generated (" + invalid
                    + " of them invalid on purpose)");
            properties.forEach((name, count) -> lines.add("    " + name + ": " + count.cases() + " cases"
                    + (count.invalid() > 0 ? " (" + count.invalid() + " invalid)" : "")));
        }
        Map<String, RunCounters.ScenarioCount> scenarios = RunCounters.scenarios();
        if (!scenarios.isEmpty()) {
            long operations = scenarios.values().stream()
                    .mapToLong(RunCounters.ScenarioCount::operations)
                    .sum();
            int rounds = scenarios.values().stream()
                    .mapToInt(RunCounters.ScenarioCount::rounds)
                    .sum();
            int threads = scenarios.values().stream()
                    .mapToInt(RunCounters.ScenarioCount::threads)
                    .max()
                    .orElse(0);
            lines.add("  concurrency: " + scenarios.size() + " scenarios, " + rounds + " rounds, " + operations
                    + " operations, up to " + threads + " threads at once");
            scenarios.forEach((name, count) -> lines.add("    " + name + ": " + count.threads() + " threads, "
                    + count.operations() + " operations, " + count.rounds() + " rounds"));
        }
        Map<String, Long> checked = EventSchemas.checked();
        if (!checked.isEmpty()) {
            lines.add("  events checked against their JSON Schema: "
                    + checked.values().stream().mapToLong(Long::longValue).sum() + ", of " + checked.size() + " types");
        }
        problems(lines);
        if (TestRun.needsDatabase()) {
            lines.add("  the test database counted " + databaseDeadlocks() + " deadlocks");
        }
        if (Stack.withDatabase()) {
            lines.add("  the stack's database counted "
                    + Stack.jdbc()
                            .sql("SELECT deadlocks FROM pg_stat_database WHERE datname = current_database()")
                            .query(Long.class)
                            .single()
                    + " deadlocks");
        }
        if (!failures.isEmpty()) {
            lines.add("  failed:");
            failures.stream().sorted().forEach(name -> lines.add("    " + name));
            lines.add("  " + TestRun.repeat());
        }
        write(lines);
    }

    /**
     * The problem types this run provoked (ADR 142). A complete make test must provoke every documented type but those
     * only the stack can (make checks the line that says so); a run of the stack keeps what it provoked for its last run,
     * which checks those. Other runs only say how many they provoked.
     */
    private static void problems(List<String> lines) {
        java.util.Set<String> seen = ProblemsSeen.seen();
        if (seen.isEmpty()) {
            return;
        }
        java.util.Set<String> documented = ProblemsSeen.documented();
        java.util.Set<String> undocumented = new java.util.TreeSet<>(seen);
        undocumented.removeAll(documented);
        lines.add("  problem types provoked: " + seen.size() + " of the " + documented.size() + " documented"
                + (undocumented.isEmpty() ? "" : "; answered but not documented: " + undocumented));
        if (Boolean.getBoolean("ledger.tests.complete")) {
            java.util.Set<String> missing = new java.util.TreeSet<>(documented);
            missing.removeAll(seen);
            missing.removeAll(ProblemsSeen.ONLY_IN_THE_STACK);
            missing.removeAll(ProblemsSeen.NO_REQUEST_REACHES.keySet());
            if (!missing.isEmpty()) {
                lines.add("  problem types never provoked: " + missing);
            } else if (undocumented.isEmpty()) {
                lines.add("  every documented problem type was provoked, but those only the stack provokes and those no"
                        + " request reaches today: " + ProblemsSeen.NO_REQUEST_REACHES.keySet());
            }
        }
        if (Stack.running()) {
            try {
                Path marks = Path.of(System.getProperty("ledger.tests.marks", "/workspace/tests/target/stack"));
                Files.createDirectories(marks);
                // A name of its own for each run: every group of the stack runs in a container of its own, where the
                // numbers of the processes start again, so a process's number could give two groups the same file. The
                // stack's script empties the folder of the marks when it starts.
                Files.writeString(
                        marks.resolve("problems-seen-" + java.util.UUID.randomUUID() + ".txt"),
                        String.join("\n", seen) + "\n",
                        StandardCharsets.UTF_8);
            } catch (IOException unwritable) {
                lines.add("  the problem types this run provoked could not be kept: " + unwritable.getMessage());
            }
        }
    }

    private static String databaseDeadlocks() {
        try (Connection connection = TestDatabase.connect();
                Statement statement = connection.createStatement();
                ResultSet row = statement.executeQuery(
                        "SELECT deadlocks FROM pg_stat_database WHERE datname = current_database()")) {
            row.next();
            return Long.toString(row.getLong(1));
        } catch (SQLException | IllegalStateException unknown) {
            return "an unknown number of";
        }
    }

    private static void write(List<String> lines) {
        String text = String.join("\n", lines) + "\n";
        String target = System.getProperty("ledger.tests.summary");
        if (target == null || target.isBlank()) {
            System.out.print(text);
            return;
        }
        try {
            Path path = Path.of(target);
            Files.createDirectories(path.getParent());
            Files.writeString(path, text, StandardCharsets.UTF_8);
        } catch (IOException unwritable) {
            System.out.print(text);
        }
    }
}
