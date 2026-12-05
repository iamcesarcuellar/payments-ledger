package com.iamcesarcuellar.ledger.tests.operations;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.common.telemetry.MoneyOperations;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;

/**
 * The objectives, the alerts and their runbooks as code (ADR 209, 212), against what the documents say and what the code
 * measures: each alert has its severity, its meaning in a sentence and its runbook, and each runbook its alert and its
 * five parts; the targets the runbooks and the guide of observability name exist in the Makefile; the objectives'
 * document says the targets and windows the rules compute; every objective has its indicator and its two alerts of
 * budget; the rehearsal's windows record what the operating ones record; the operations that move money are the same
 * in the code, in the objectives' rules and in the collector's sampling; and no program of the observability container
 * reports its use, in compose and in the cluster alike (ADR 216, 217).
 */
@Tag("unit")
class ObservabilityAsCodeTest {

    private static final Path OBSERVABILITY =
            Path.of(System.getProperty("ledger.tests.observability", "/observability"));
    private static final Path DOCS = Path.of(System.getProperty("ledger.tests.docs", "/docs"));
    private static final Path MAKEFILE = Path.of(System.getProperty("ledger.tests.makefile", "/compose/Makefile"));
    private static final Path COMPOSE = Path.of(System.getProperty("ledger.tests.compose", "/compose/compose.yaml"));
    private static final Path CLUSTER_OBSERVABILITY =
            Path.of(System.getProperty("ledger.tests.cluster-observability", "/compose/observability.tf"));
    private static final String RUNBOOKS_URL =
            "https://github.com/iamcesarcuellar/payments-ledger/blob/main/docs/operations/runbooks/";
    private static final List<String> RUNBOOK_PARTS = List.of(
            "## What it means", "## How to confirm", "## What to do", "## How to know it passed", "## What not to do");

    private record Alert(String name, String severity, String summary, String runbook, String expression) {}

    @Test
    void everyAlertHasItsSeverityItsMeaningAndARunbookThatExists() {
        List<Alert> alerts = alerts();
        assertThat(alerts).hasSizeGreaterThanOrEqualTo(16);
        for (Alert alert : alerts) {
            assertThat(alert.severity()).as(alert.name() + "'s severity").isIn("critical", "warning");
            assertThat(alert.summary())
                    .as(alert.name() + "'s meaning")
                    .isNotBlank()
                    .endsWith(".");
            assertThat(alert.summary().split("\\. ", -1))
                    .as(alert.name() + "'s meaning, in one sentence")
                    .hasSize(1);
            assertThat(alert.runbook())
                    .as(alert.name() + "'s runbook")
                    .startsWith(RUNBOOKS_URL)
                    .endsWith(".md");
            Path runbook =
                    DOCS.resolve("operations/runbooks").resolve(alert.runbook().substring(RUNBOOKS_URL.length()));
            assertThat(runbook).as(alert.name() + "'s runbook").isRegularFile();
            assertThat(read(runbook)).as(runbook + " names its alert").contains(alert.name());
        }
    }

    @Test
    void everyRunbookAnswersAnAlertInItsFiveParts() {
        Set<String> named = new TreeSet<>();
        alerts().forEach(alert -> named.add(alert.runbook().substring(RUNBOOKS_URL.length())));
        Set<String> written = new TreeSet<>();
        try (Stream<Path> files = Files.list(DOCS.resolve("operations/runbooks"))) {
            files.filter(file -> file.toString().endsWith(".md"))
                    .forEach(file -> written.add(file.getFileName().toString()));
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
        assertThat(written).as("the runbooks, each the runbook of an alert").isEqualTo(named);
        for (String file : written) {
            String text = read(DOCS.resolve("operations/runbooks").resolve(file));
            int at = -1;
            for (String part : RUNBOOK_PARTS) {
                int next = text.indexOf("\n" + part + "\n");
                assertThat(next)
                        .as(file + " has, after the part before, its part " + part)
                        .isGreaterThan(at);
                at = next;
            }
        }
    }

    @Test
    void everyTargetTheRunbooksAndTheGuidesNameIsInTheMakefile() {
        Set<String> targets = makeTargets();
        List<Path> documents = new ArrayList<>();
        try (Stream<Path> files = Files.list(DOCS.resolve("operations/runbooks"))) {
            files.filter(file -> file.toString().endsWith(".md")).forEach(documents::add);
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
        for (String guide : List.of("observability.md", "alerts.md", "objectives.md", "signals.md")) {
            if (Files.exists(DOCS.resolve("operations").resolve(guide))) {
                documents.add(DOCS.resolve("operations").resolve(guide));
            }
        }
        List<String> missing = new ArrayList<>();
        Pattern code = Pattern.compile("```[a-z]*\\n(.*?)```|`([^`\\n]+)`", Pattern.DOTALL);
        Pattern make = Pattern.compile("(?:^|[\\s;&|(])make ([a-z][a-z0-9-]*)", Pattern.MULTILINE);
        for (Path document : documents) {
            Matcher block = code.matcher(read(document));
            while (block.find()) {
                String command = block.group(1) != null ? block.group(1) : block.group(2);
                Matcher found = make.matcher(command);
                while (found.find()) {
                    if (!targets.contains(found.group(1))) {
                        missing.add(document.getFileName() + ": make " + found.group(1));
                    }
                }
            }
        }
        assertThat(targets).contains("test-alerts", "test-alert-rules", "test-dashboards", "obs-up", "obs-down");
        assertThat(missing)
                .as("targets named by the runbooks and guides that the Makefile does not have")
                .isEmpty();
    }

    @Test
    void theObjectivesDocumentSaysWhatTheRulesCompute() {
        Map<String, Double> targets = objectives();
        assertThat(targets.keySet())
                .containsExactlyInAnyOrder(
                        "money-availability", "money-latency", "event-delivery", "event-backlog", "background-work");
        String window = windowOf(OBSERVABILITY.resolve("windows/operating.yaml"), "slo:error_ratio:objective_window");
        assertThat(window).as("the objectives' window in operation").isEqualTo("28d");

        Map<String, List<String>> rows = tableRows(read(DOCS.resolve("operations/objectives.md")));
        assertThat(rows.keySet())
                .as("the objectives of docs/operations/objectives.md")
                .isEqualTo(targets.keySet());
        targets.forEach((slo, target) -> {
            List<String> cells = rows.get(slo);
            assertThat(cells).as(slo + " in the document: its target").contains(percent(target) + " %");
            assertThat(cells).as(slo + " in the document: its window").contains("28 days");
            assertThat(cells)
                    .as(slo + " in the document: its budget")
                    .anyMatch(cell -> cell.startsWith(percent(1 - target) + " %"));
        });
    }

    @Test
    void everyObjectiveHasItsIndicatorAndItsTwoAlertsOfBudget() {
        Map<String, Object> rules = yaml(OBSERVABILITY.resolve("rules/objectives.yaml"));
        Set<String> events = new TreeSet<>();
        Set<String> bad = new TreeSet<>();
        for (Map<String, Object> rule : rules(rules)) {
            String slo = String.valueOf(labels(rule).get("slo"));
            if ("slo:events:rate1m".equals(rule.get("record"))) {
                events.add(slo);
            }
            if ("slo:bad_events:rate1m".equals(rule.get("record"))) {
                bad.add(slo);
            }
        }
        Set<String> objectives = objectives().keySet();
        assertThat(events).as("the objectives that count what they judge").isEqualTo(objectives);
        assertThat(bad).as("the objectives that count what missed").isEqualTo(objectives);
        Set<String> names = new TreeSet<>();
        alerts().forEach(alert -> names.add(alert.name()));
        for (String slo : objectives) {
            String name = Arrays.stream(slo.split("-", -1))
                    .map(word -> Character.toUpperCase(word.charAt(0)) + word.substring(1))
                    .reduce("", String::concat);
            assertThat(names).contains(name + "BudgetFastBurn", name + "BudgetSlowBurn");
            for (String burn : List.of("FastBurn", "SlowBurn")) {
                Alert alert = alerts().stream()
                        .filter(one -> one.name().equals(name + "Budget" + burn))
                        .findFirst()
                        .orElseThrow();
                assertThat(alert.expression()).contains("slo=\"" + slo + "\"");
                assertThat(alert.severity()).isEqualTo(burn.equals("FastBurn") ? "critical" : "warning");
            }
        }
    }

    @Test
    void theRehearsalsWindowsRecordWhatTheOperatingOnesRecord() {
        assertThat(records(OBSERVABILITY.resolve("windows/rehearsal.yaml")))
                .isEqualTo(records(OBSERVABILITY.resolve("windows/operating.yaml")));
        assertThat(windowOf(OBSERVABILITY.resolve("windows/rehearsal.yaml"), "slo:error_ratio:objective_window"))
                .as("the rehearsal's window of the objectives")
                .isEqualTo("30m");
    }

    @Test
    void theOperationsThatMoveMoneyAreTheSameInTheCodeTheRulesAndTheSampling() {
        Set<String> code = new TreeSet<>(MoneyOperations.ROUTES);
        Pattern routes =
                Pattern.compile("http_request_method=\"" + MoneyOperations.METHOD + "\",http_route=~\"([^\"]+)\"");
        int indicators = 0;
        for (Map<String, Object> rule : rules(yaml(OBSERVABILITY.resolve("rules/objectives.yaml")))) {
            Matcher found = routes.matcher(String.valueOf(rule.get("expr")));
            if (found.find()) {
                indicators++;
                assertThat(new TreeSet<>(List.of(found.group(1).split("\\|", -1))))
                        .as(rule.get("record") + "'s routes")
                        .isEqualTo(code);
            }
        }
        assertThat(indicators).as("the indicators of the money operations").isEqualTo(2);

        Map<String, Object> collector = yaml(OBSERVABILITY.resolve("otelcol.yaml"));
        Map<String, Object> sampling = map(map(collector.get("processors")).get("tail_sampling"));
        Map<String, Object> money = list(sampling.get("policies")).stream()
                .map(ObservabilityAsCodeTest::map)
                .filter(policy -> "money-operations".equals(policy.get("name")))
                .findFirst()
                .orElseThrow(() -> new AssertionError("no policy money-operations in the collector's sampling"));
        Set<String> sampled = new TreeSet<>();
        Set<String> methods = new TreeSet<>();
        for (Object sub : list(map(money.get("and")).get("and_sub_policy"))) {
            Map<String, Object> attribute = map(map(sub).get("string_attribute"));
            List<String> values =
                    list(attribute.get("values")).stream().map(String::valueOf).toList();
            if ("http.route".equals(attribute.get("key"))) {
                sampled.addAll(values);
            }
            if ("http.request.method".equals(attribute.get("key"))) {
                methods.addAll(values);
            }
        }
        assertThat(sampled).as("the routes the collector always keeps").isEqualTo(code);
        assertThat(methods).as("the method the collector always keeps").containsExactly(MoneyOperations.METHOD);
    }

    @Test
    void noProgramOfTheObservabilityContainerReportsItsUseInComposeOrInTheCluster() {
        assertThat(map(yaml(OBSERVABILITY.resolve("tempo.yaml")).get("usage_report"))
                        .get("reporting_enabled"))
                .as("Tempo's report of its use")
                .isEqualTo(false);
        assertThat(map(yaml(OBSERVABILITY.resolve("loki.yaml")).get("analytics"))
                        .get("reporting_enabled"))
                .as("Loki's report of its use")
                .isEqualTo(false);

        LoaderOptions options = new LoaderOptions();
        options.setMaxAliasesForCollections(1000);
        Map<String, Object> services =
                map(new Yaml(options).<Map<String, Object>>load(read(COMPOSE)).get("services"));
        Map<String, String> compose = environment(services.get("observability"));
        assertThat(compose)
                .as("the observability container's environment in compose.yaml")
                .containsEntry("PYROSCOPE_EXTRA_ARGS", "-usage-stats.enabled=false -self-profiling.disable-push=true")
                .containsEntry("GF_ANALYTICS_REPORTING_ENABLED", "false")
                .containsEntry("GF_ANALYTICS_CHECK_FOR_UPDATES", "false")
                .containsEntry("GF_ANALYTICS_CHECK_FOR_PLUGIN_UPDATES", "false")
                .containsEntry("GF_PLUGINS_PREINSTALL_DISABLED", "true");
        assertThat(environment(services.get("stack-observability")))
                .as("the stack under test's observability container keeps the development one's environment")
                .containsAllEntriesOf(compose);

        Matcher block =
                Pattern.compile("(?s)\\n  environment = \\{\\n(.*?)\\n  }\\n").matcher(read(CLUSTER_OBSERVABILITY));
        assertThat(block.find())
                .as("the environment of the cluster's observability container")
                .isTrue();
        Map<String, String> cluster = new TreeMap<>();
        Matcher entry = Pattern.compile("^\\s*([A-Z_]+)\\s*=\\s*\"([^\"]*)\"\\s*$", Pattern.MULTILINE)
                .matcher(block.group(1));
        while (entry.find()) {
            cluster.put(entry.group(1), entry.group(2));
        }
        assertThat(cluster)
                .as("the cluster's observability container, against compose's")
                .isEqualTo(compose);
    }

    private static Map<String, String> environment(Object service) {
        Map<String, String> environment = new TreeMap<>();
        map(map(service).get("environment")).forEach((key, value) -> environment.put(key, String.valueOf(value)));
        return environment;
    }

    // What the files say.

    private static List<Alert> alerts() {
        List<Alert> alerts = new ArrayList<>();
        for (Map<String, Object> rule : rules(yaml(OBSERVABILITY.resolve("rules/alerts.yaml")))) {
            if (rule.get("alert") == null) {
                continue;
            }
            Map<String, Object> annotations = map(rule.getOrDefault("annotations", Map.of()));
            alerts.add(new Alert(
                    String.valueOf(rule.get("alert")),
                    String.valueOf(labels(rule).get("severity")),
                    String.valueOf(annotations.getOrDefault("summary", "")),
                    String.valueOf(annotations.getOrDefault("runbook_url", "")),
                    String.valueOf(rule.get("expr"))));
        }
        return alerts;
    }

    private static Map<String, Double> objectives() {
        Map<String, Double> targets = new LinkedHashMap<>();
        Pattern vector = Pattern.compile("vector\\(([0-9.]+)\\)");
        for (Map<String, Object> rule : rules(yaml(OBSERVABILITY.resolve("rules/objectives.yaml")))) {
            if ("slo:objective".equals(rule.get("record"))) {
                Matcher found = vector.matcher(String.valueOf(rule.get("expr")));
                assertThat(found.find()).as("an objective's target: " + rule).isTrue();
                targets.put(String.valueOf(labels(rule).get("slo")), Double.parseDouble(found.group(1)));
            }
        }
        return targets;
    }

    private static Set<String> records(Path file) {
        Set<String> records = new LinkedHashSet<>();
        for (Map<String, Object> rule : rules(yaml(file))) {
            records.add(String.valueOf(rule.get("record")));
        }
        return records;
    }

    private static String windowOf(Path file, String record) {
        for (Map<String, Object> rule : rules(yaml(file))) {
            if (record.equals(rule.get("record"))) {
                Matcher found = Pattern.compile("\\[([0-9]+[smhdw])]").matcher(String.valueOf(rule.get("expr")));
                assertThat(found.find()).as(record + " has a window").isTrue();
                return found.group(1);
            }
        }
        throw new AssertionError(file + " records no " + record);
    }

    /** The targets of the Makefile: every name before a colon at the start of a line, grouped ones included. */
    private static Set<String> makeTargets() {
        Set<String> targets = new TreeSet<>();
        Pattern rule = Pattern.compile("^([a-z][a-z0-9 -]*):(?!=)", Pattern.MULTILINE);
        Matcher found = rule.matcher(read(MAKEFILE));
        while (found.find()) {
            targets.addAll(List.of(found.group(1).trim().split(" +", -1)));
        }
        return targets;
    }

    /** The rows of a document's tables whose first cell is a name in backticks, by that name. */
    private static Map<String, List<String>> tableRows(String text) {
        Map<String, List<String>> rows = new LinkedHashMap<>();
        Pattern row = Pattern.compile("^\\| `([a-z][a-z-]*)` \\|(.*)\\|$", Pattern.MULTILINE);
        Matcher found = row.matcher(text);
        while (found.find()) {
            rows.put(
                    found.group(1),
                    Arrays.stream(found.group(2).split("\\|", -1))
                            .map(String::trim)
                            .toList());
        }
        return rows;
    }

    /** A share as a percentage, as the documents write it: 0.999 is 99.9, 0.005 is 0.5. */
    private static String percent(double share) {
        return java.math.BigDecimal.valueOf(share * 100)
                .setScale(3, java.math.RoundingMode.HALF_UP)
                .stripTrailingZeros()
                .toPlainString();
    }

    private static List<Map<String, Object>> rules(Map<String, Object> file) {
        List<Map<String, Object>> rules = new ArrayList<>();
        for (Object group : list(file.get("groups"))) {
            for (Object rule : list(map(group).get("rules"))) {
                rules.add(map(rule));
            }
        }
        return rules;
    }

    private static Map<String, Object> labels(Map<String, Object> rule) {
        return map(rule.getOrDefault("labels", Map.of()));
    }

    private static Map<String, Object> yaml(Path file) {
        LoaderOptions options = new LoaderOptions();
        return new Yaml(options).load(read(file));
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> map(Object value) {
        assertThat(value).isInstanceOf(Map.class);
        return (Map<String, Object>) value;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> list(Object value) {
        assertThat(value).isInstanceOf(List.class);
        return (List<Object>) value;
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
    }
}
