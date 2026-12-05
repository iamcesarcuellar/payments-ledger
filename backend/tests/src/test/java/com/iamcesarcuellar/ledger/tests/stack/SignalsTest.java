package com.iamcesarcuellar.ledger.tests.stack;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Telemetry;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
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
import org.assertj.core.api.SoftAssertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * What the services exported as metrics during the whole run, counted after every other test of the stack, its chaos
 * included (ADR 207). No process exports more series than the cap, and the stack no more than its own; every label the
 * services put on a series is in the catalogue of signals (docs/operations/signals.md) and takes, on any one metric over
 * the whole run, no more values than the catalogue allows it, so that an identifier of a person, an organization or a
 * payment could not become a label unseen (ADR 208, 215); every metric exported is in the catalogue; and every metric the
 * catalogue names was exported, unless the catalogue says it appears only on its first event, and then the code still
 * names it. Every check is made and reported, and the figures printed, before the test fails for any of them.
 */
@Tag("stack-last")
class SignalsTest {

    /**
     * The series the services of the product exported. The observability container's own programs report under other
     * names; the series Prometheus writes itself, the alerts' states and the rules' recordings (ADR 209, 212), keep the
     * labels of the series they come from, and are left out: no service exports them.
     */
    private static final String PRODUCT = "{service_name=~\"ledger-api|ledger-worker|rail-simulator\","
            + "__name__!~\"ALERTS|ALERTS_FOR_STATE|.+:.+\"}";

    /** The cap on the series one process of a service exports at once (ADR 207). */
    static final int SERIES_PER_PROCESS = 2_500;

    /** The cap on the series the whole stack under test exports at once, with every process of every service. */
    static final int SERIES_IN_ALL = 12_000;

    /** What a metric's exported name may add to its instrument's: its kind, then its unit, then a maximum's mark. */
    private static final List<List<String>> SUFFIXES = List.of(
            List.of("_total", "_bucket", "_count", "_sum"),
            List.of(
                    "_seconds",
                    "_milliseconds",
                    "_nanoseconds",
                    "_bytes",
                    "_ratio",
                    "_buffers",
                    "_classes",
                    "_threads"),
            List.of("_max"));

    /** The series Prometheus itself writes from what it receives: the resource's attributes, once per process. */
    private static final Set<String> TRANSLATION = Set.of("target_info");

    private static final Pattern LABEL_ROW = Pattern.compile("^\\| `([a-z_]+)` \\| (\\d+) \\|");
    private static final Pattern METRIC_ROW = Pattern.compile("^\\| `([a-z0-9_.]+)` \\|");
    private static final String FIRST_EVENT = "(appears on its first event)";

    @Test
    void theMetricsKeepToTheirCapTheirLabelsAndTheirCatalog() throws IOException {
        Catalog catalog =
                catalog(Path.of(System.getProperty("ledger.tests.docs", "/docs"), "operations", "signals.md"));

        Map<String, Integer> perProcess = new TreeMap<>();
        for (JsonNode series : Telemetry.query("count by (service_name, service_instance_id) (" + PRODUCT + ")")) {
            perProcess.put(
                    series.path("metric").path("service_name").asString("") + " "
                            + series.path("metric").path("service_instance_id").asString(""),
                    (int) Double.parseDouble(series.path("value").path(1).asString("0")));
        }
        int inAll = perProcess.values().stream().mapToInt(Integer::intValue).sum();
        SoftAssertions checks = new SoftAssertions();
        checks.assertThat(perProcess).as("the processes that export now").isNotEmpty();
        Map<String, Integer> overTheCap = new TreeMap<>(perProcess);
        overTheCap.values().removeIf(count -> count <= SERIES_PER_PROCESS);
        checks.assertThat(overTheCap)
                .as("the processes whose series now pass the cap of " + SERIES_PER_PROCESS)
                .isEmpty();
        checks.assertThat(inAll).as("the series of the whole stack now").isLessThanOrEqualTo(SERIES_IN_ALL);

        // Every series of the run, also those of a process the chaos killed: each label's values are counted per
        // metric,
        // as the catalogue bounds them.
        List<Map<String, String>> run = Telemetry.series(PRODUCT);
        Map<String, Map<String, Set<String>>> valuesByLabel = new TreeMap<>();
        Set<String> exported = new TreeSet<>();
        for (Map<String, String> series : run) {
            String metric = series.get("__name__");
            exported.add(metric);
            series.forEach((label, value) -> {
                if (!label.equals("__name__")) {
                    valuesByLabel
                            .computeIfAbsent(label, any -> new TreeMap<>())
                            .computeIfAbsent(metric, any -> new TreeSet<>())
                            .add(value);
                }
            });
        }
        Set<String> unknown = new TreeSet<>(valuesByLabel.keySet());
        unknown.removeAll(catalog.labels().keySet());
        checks.assertThat(unknown)
                .as("labels the services send that the catalogue does not name")
                .isEmpty();
        Map<String, Integer> taken = new TreeMap<>();
        List<String> beyond = new ArrayList<>();
        valuesByLabel.forEach((label, byMetric) -> {
            Map.Entry<String, Set<String>> most = byMetric.entrySet().stream()
                    .max(Map.Entry.comparingByValue((one, other) -> Integer.compare(one.size(), other.size())))
                    .orElseThrow();
            int bound = catalog.labels().getOrDefault(label, 0);
            taken.put(label, most.getValue().size());
            if (most.getValue().size() > bound) {
                beyond.add(label + " took " + most.getValue().size() + " values on " + most.getKey() + ", at most "
                        + bound);
            }
        });
        checks.assertThat(beyond)
                .as("labels beyond the values the catalogue allows them on one metric")
                .isEmpty();

        exported.removeAll(TRANSLATION);
        Set<String> instruments = new TreeSet<>();
        List<String> notCatalogued = new ArrayList<>();
        for (String name : exported) {
            Set<String> forms = instruments(name);
            instruments.addAll(forms);
            if (forms.stream().noneMatch(catalog.metrics().keySet()::contains)) {
                notCatalogued.add(name);
            }
        }
        checks.assertThat(notCatalogued)
                .as("metrics the services export that the catalogue does not name")
                .isEmpty();

        List<String> neverExported = new ArrayList<>();
        List<String> notYetSeen = new ArrayList<>();
        Set<String> code = null;
        for (Map.Entry<String, Metric> metric : catalog.metrics().entrySet()) {
            if (instruments.contains(metric.getKey())) {
                continue;
            }
            if (!metric.getValue().onFirstEvent()) {
                neverExported.add(metric.getValue().name());
                continue;
            }
            notYetSeen.add(metric.getValue().name());
            if (metric.getValue().name().startsWith("ledger.")
                    || metric.getValue().name().startsWith("rail.")) {
                if (code == null) {
                    code = namesInTheCode(Path.of(System.getProperty("ledger.tests.sources", "/workspace")));
                }
                if (!code.contains(metric.getValue().name())) {
                    neverExported.add(metric.getValue().name() + " (and no code names it)");
                }
            }
        }
        checks.assertThat(neverExported)
                .as("metrics the catalogue names that the services never exported")
                .isEmpty();

        System.out.println("telemetry: " + inAll + " series now from " + perProcess.size()
                + " processes, the most from one "
                + perProcess.values().stream().mapToInt(Integer::intValue).max().orElse(0)
                + " (caps " + SERIES_PER_PROCESS + " per process, " + SERIES_IN_ALL + " in all); " + run.size()
                + " series over the whole run; " + exported.size()
                + " metric names exported, " + catalog.metrics().size() + " instruments in the catalogue, "
                + notYetSeen.size() + " of them not seen in this run, as the catalogue allows: " + notYetSeen);
        System.out.println("telemetry: the most values each label took on one metric over the run, against the "
                + "catalogue's bound: " + bounds(taken, catalog));
        checks.assertAll();
    }

    private static String bounds(Map<String, Integer> taken, Catalog catalog) {
        List<String> each = new ArrayList<>();
        taken.forEach((label, values) ->
                each.add(label + " " + values + "/" + catalog.labels().get(label)));
        return String.join(", ", each);
    }

    /** The instrument names an exported name may come from, in the catalogue's form: dots for every underscore. */
    static Set<String> instruments(String exported) {
        List<String> forms = List.of(exported);
        for (List<String> level : SUFFIXES) {
            List<String> stripped = new ArrayList<>(forms);
            for (String form : forms) {
                for (String suffix : level) {
                    if (form.endsWith(suffix) && form.length() > suffix.length()) {
                        stripped.add(form.substring(0, form.length() - suffix.length()));
                    }
                }
            }
            forms = stripped;
        }
        Set<String> names = new LinkedHashSet<>();
        forms.forEach(form -> names.add(form.replace('_', '.')));
        return names;
    }

    record Metric(String name, boolean onFirstEvent) {}

    record Catalog(Map<String, Integer> labels, Map<String, Metric> metrics) {}

    static Catalog catalog(Path file) throws IOException {
        Map<String, Integer> labels = new LinkedHashMap<>();
        Map<String, Metric> metrics = new LinkedHashMap<>();
        String section = "";
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            if (line.startsWith("## ")) {
                section = line.substring(3).trim();
                continue;
            }
            if (section.equals("Labels")) {
                Matcher row = LABEL_ROW.matcher(line);
                if (row.find()) {
                    labels.put(row.group(1), Integer.parseInt(row.group(2)));
                }
            } else if (section.equals("Metrics")) {
                Matcher row = METRIC_ROW.matcher(line);
                if (row.find()) {
                    String name = row.group(1);
                    metrics.put(name.replace('_', '.'), new Metric(name, line.contains(FIRST_EVENT)));
                }
            }
        }
        assertThat(labels).as("the labels of the catalogue of signals").isNotEmpty();
        assertThat(metrics).as("the metrics of the catalogue of signals").isNotEmpty();
        return new Catalog(labels, metrics);
    }

    /** Every string literal of the services' main sources that looks like the name of an instrument of the product. */
    private static Set<String> namesInTheCode(Path sources) {
        Pattern literal = Pattern.compile("\"((?:ledger|rail)\\.[a-z0-9_.]+)\"");
        Set<String> names = new TreeSet<>();
        try (Stream<Path> files = Files.walk(sources)) {
            for (Path file : files.filter(path ->
                            path.toString().endsWith(".java") && path.toString().contains("/src/main/java/"))
                    .toList()) {
                Matcher found = literal.matcher(Files.readString(file, StandardCharsets.UTF_8));
                while (found.find()) {
                    names.add(found.group(1));
                }
            }
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
        assertThat(names).as("the instruments' names in " + sources).isNotEmpty();
        return names;
    }
}
