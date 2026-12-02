package com.iamcesarcuellar.ledger.tests.contracts;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.JavaParameter;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The boundaries of the modules (ADR 2), beyond what their Maven dependencies allow: a domain module uses another only
 * through that module's own package and its events' bodies, never its internal, web or jobs packages, except the seams
 * the ADRs name; no domain module uses a service, and the common module uses neither; and each module's SQL names its
 * own schema only. Also: no controller's parameter but a request body carries a constraint, so that every invalid value
 * is answered by a documented problem (an unmapped method-validation error cannot arise).
 */
@Tag("unit")
class ArchitectureTest {

    private static final String ROOT = "com.iamcesarcuellar.ledger.";
    private static final List<String> MODULES =
            List.of("identity", "accounts", "ledger", "payments", "payouts", "pricing", "reconciliation", "webhooks");
    private static final List<String> SERVICES = List.of("api", "worker", "simulator");

    /**
     * The seams the decisions allow, by the class that crosses: payouts and reconciliation sign their messages to the
     * simulated bank and rail with the payments module's rail pieces (ADR 67, 90); reconciliation reads the body of the
     * movement event (ADR 91).
     */
    private static final Map<String, Set<String>> SEAMS = Map.of(
            "payouts", Set.of(ROOT + "payments.rail.simulator.RailSignatures", ROOT + "payments.rail.simulator.Xml"),
            "reconciliation",
                    Set.of(
                            ROOT + "payments.rail.simulator.RailSignatures",
                            ROOT + "payments.rail.simulator.Xml",
                            ROOT + "payments.rail.simulator.RailProperties"));

    private static final JavaClasses CLASSES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_JARS)
            .importPackages("com.iamcesarcuellar.ledger");

    @Test
    void aModuleUsesAnotherOnlyThroughItsOwnPackageItsEventsAndTheNamedSeams() {
        List<String> crossings = new ArrayList<>();
        for (JavaClass type : CLASSES) {
            String module = moduleOf(type.getPackageName());
            if (module == null) {
                continue;
            }
            for (Dependency dependency : type.getDirectDependenciesFromSelf()) {
                JavaClass target = dependency.getTargetClass().getBaseComponentType();
                String other = moduleOf(target.getPackageName());
                if (other == null || other.equals(module)) {
                    continue;
                }
                String published = ROOT + other;
                String topLevel = target.getName().contains("$")
                        ? target.getName().substring(0, target.getName().indexOf('$'))
                        : target.getName();
                boolean allowed = target.getPackageName().equals(published)
                        || target.getPackageName().equals(published + ".events")
                        || SEAMS.getOrDefault(module, Set.of()).contains(topLevel);
                if (!allowed) {
                    crossings.add(type.getName() + " → " + target.getName());
                }
            }
        }
        assertThat(new TreeSet<>(crossings))
                .as("uses of what another module keeps for itself")
                .isEmpty();
    }

    @Test
    void noDomainModuleUsesAServiceAndTheCommonModuleUsesNeither() {
        List<String> wrong = new ArrayList<>();
        for (JavaClass type : CLASSES) {
            boolean common = type.getPackageName().startsWith(ROOT + "common");
            if (moduleOf(type.getPackageName()) == null && !common) {
                continue;
            }
            for (Dependency dependency : type.getDirectDependenciesFromSelf()) {
                String target =
                        dependency.getTargetClass().getBaseComponentType().getPackageName();
                boolean service = SERVICES.stream()
                        .anyMatch(name -> target.equals(ROOT + name) || target.startsWith(ROOT + name + "."));
                if (service || (common && moduleOf(target) != null)) {
                    wrong.add(
                            type.getName() + " → " + dependency.getTargetClass().getName());
                }
            }
        }
        assertThat(new TreeSet<>(wrong)).isEmpty();
    }

    @Test
    void noControllerParameterButARequestBodyCarriesAConstraint() {
        List<String> constrained = new ArrayList<>();
        for (JavaClass type : CLASSES) {
            if (!type.isAnnotatedWith("org.springframework.web.bind.annotation.RestController")) {
                continue;
            }
            for (JavaMethod method : type.getMethods()) {
                for (JavaParameter parameter : method.getParameters()) {
                    boolean body = parameter.isAnnotatedWith("org.springframework.web.bind.annotation.RequestBody");
                    boolean constraint = parameter.getAnnotations().stream()
                            .anyMatch(annotation ->
                                    annotation.getRawType().getPackageName().equals("jakarta.validation.constraints"));
                    if (constraint && !body) {
                        constrained.add(
                                type.getSimpleName() + "." + method.getName() + " parameter " + parameter.getIndex());
                    }
                }
            }
        }
        assertThat(constrained)
                .as("parameters whose constraints would raise an unmapped method-validation error")
                .isEmpty();
    }

    /**
     * Each module's SQL names its own schema only. Its migrations may name another module's schema in a foreign key, the
     * guarantee that crosses the seam on purpose (ADR 26), and in the two backfills that read what existed when a module
     * began; the simulator's SQL names its three schemas and never the ledger's (ADR 43).
     */
    @Test
    void eachModulesSqlNamesItsOwnSchema() throws IOException {
        Path sources = Path.of(System.getProperty("ledger.tests.sources", "/workspace"));
        Map<String, Set<String>> owned = Map.ofEntries(
                Map.entry("common", Set.of("common")),
                Map.entry("domain/identity", Set.of("identity")),
                Map.entry("domain/accounts", Set.of("accounts")),
                Map.entry("domain/ledger", Set.of("ledger")),
                Map.entry("domain/payments", Set.of("payments")),
                Map.entry("domain/payouts", Set.of("payouts")),
                Map.entry("domain/pricing", Set.of("pricing")),
                Map.entry("domain/reconciliation", Set.of("reconciliation")),
                Map.entry("domain/webhooks", Set.of("webhooks")),
                Map.entry("services/rail-simulator", Set.of("rail", "bank", "receiver")));
        Set<String> backfills = Set.of(
                "V002__accounts.sql:SELECT id, 0, created_at, now() FROM identity.organizations;",
                "V003__ledger.sql:FROM accounts.accounts WHERE kind = 'posting';");
        Pattern named =
                Pattern.compile("\\b(FROM|JOIN|INTO|UPDATE|TABLE|ON)\\s+(identity|accounts|ledger|payments|payouts"
                        + "|pricing|reconciliation|webhooks|common|rail|bank|receiver)\\.[a-z_]+");
        List<String> foreign = new ArrayList<>();
        for (Map.Entry<String, Set<String>> module : owned.entrySet()) {
            Path main = sources.resolve(module.getKey()).resolve("src/main");
            try (Stream<Path> files = Files.walk(main)) {
                for (Path file : files.filter(path -> path.toString().endsWith(".java")
                                || path.toString().endsWith(".sql"))
                        .toList()) {
                    List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
                    for (String line : lines) {
                        Matcher match = named.matcher(line);
                        while (match.find()) {
                            String schema = match.group(2);
                            if (module.getValue().contains(schema)
                                    || backfills.contains(file.getFileName() + ":" + line.strip())) {
                                continue;
                            }
                            foreign.add(main.relativize(file) + ": " + line.strip());
                        }
                    }
                }
            }
        }
        assertThat(foreign).as("SQL that names another module's schema").isEmpty();
    }

    /**
     * Signatures, digests and secrets are compared in constant time (ADR 164): no product code compares two arrays of
     * bytes or characters with {@code Arrays.equals}, {@code compare} or {@code mismatch}, which stop at the first
     * difference and so tell how much of a guess was right; {@code MessageDigest.isEqual} takes the same time whatever
     * the difference.
     */
    @Test
    void noArrayOfBytesIsComparedByAMethodThatStopsAtTheFirstDifference() {
        Set<String> stopping = Set.of("equals", "compare", "mismatch");
        List<String> calls = new ArrayList<>();
        for (JavaClass type : CLASSES) {
            type.getMethodCallsFromSelf().forEach(call -> {
                var target = call.getTarget();
                boolean arrays = target.getOwner().isEquivalentTo(java.util.Arrays.class)
                        && stopping.contains(target.getName())
                        && target.getRawParameterTypes().stream()
                                .anyMatch(parameter -> parameter.isEquivalentTo(byte[].class)
                                        || parameter.isEquivalentTo(char[].class));
                if (arrays) {
                    calls.add(call.getDescription());
                }
            });
        }
        assertThat(calls)
                .as("arrays of bytes compared with Arrays instead of MessageDigest.isEqual")
                .isEmpty();
    }

    /** The domain module a package belongs to, or null for common, the services and anything else. */
    private static String moduleOf(String packageName) {
        for (String module : MODULES) {
            if (packageName.equals(ROOT + module) || packageName.startsWith(ROOT + module + ".")) {
                return module;
            }
        }
        return null;
    }
}
