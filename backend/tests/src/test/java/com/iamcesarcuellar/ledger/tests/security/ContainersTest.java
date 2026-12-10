package com.iamcesarcuellar.ledger.tests.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;

/**
 * How the stacks run their containers (ADR 177), read from the repository's compose.yaml as Docker reads it, anchors and
 * merges included: every service of the product (and every one of the stack under test) runs as a user without
 * privileges, on a read-only file system with a temporary space of its own, without capabilities, unable to gain
 * privileges and with a cap on its processes; publishes a port on 127.0.0.1 only, and no data service publishes one;
 * logs in to the database as its own role (ADR 176); every database logs its errors without their detail and without
 * the statement that caused them (ADR 179); and no container of the file mounts Docker's socket, runs privileged or
 * restarts by itself. A service that does not run this way is named here with its reason and the day it is reviewed
 * (ADR 182).
 */
@Tag("security")
class ContainersTest {

    /** Why a service keeps its image's defaults, and the day that reason is reviewed again. */
    private record Kept(String reason, LocalDate review) {

        Kept(String reason) {
            this(reason, LocalDate.of(2027, 12, 1));
        }
    }

    /** The services that keep their image's defaults, each with why. */
    private static final Map<String, Kept> NOT_HARDENED = Map.ofEntries(
            Map.entry(
                    "observability",
                    new Kept("its all-in-one image starts its programs as root and writes inside its own folders; a"
                            + " tool behind its own profile, which no service of the product depends on")),
            Map.entry(
                    "stack-observability",
                    new Kept("the same all-in-one image, for the stack under test: it receives the stack's telemetry"
                            + " and keeps none of it after the run")),
            Map.entry(
                    "tests", new Kept("the tests' runner: Maven compiles and forks the tests' JVMs in its workspace")),
            Map.entry("stack-tests", new Kept("the stack's tests' runner, as the tests' runner")),
            Map.entry("stack-guide", new Kept("runs the API guide's examples with curl against the stack under test")),
            Map.entry("web-tools", new Kept("the panel's type checks and unit tests, with no network")),
            Map.entry("web-browser", new Kept("the browser of the panel's tests")),
            Map.entry("check-oasdiff", new Kept("a check over the repository, read-only, with no network")),
            Map.entry("check-hadolint", new Kept("a check over the repository, read-only, with no network")),
            Map.entry("check-actionlint", new Kept("a check over the repository, read-only, with no network")),
            Map.entry("check-lychee", new Kept("a check over the repository, read-only, with no network")),
            Map.entry("check-spectral", new Kept("a check over the repository, read-only, with no network")),
            Map.entry(
                    "check-trivy",
                    new Kept("a check of the dependencies and the saved images, as the host's user, with a cache of its"
                            + " own that each script hands to that user first")),
            Map.entry("check-gitleaks", new Kept("a check over the repository, read-only, with no network")),
            Map.entry(
                    "check-iso20022-download",
                    new Kept("downloads the official schemas into the tests' build folder")));

    /** The runners of the tests and the panel's tools; with every check-* service, they run as the host's user. */
    private static final Set<String> TOOLS =
            Set.of("tests", "stack-tests", "stack-guide", "stack-load", "stack-figures", "web-tools", "web-browser");

    /** The user every container of the tests and the checks names (ADR 177). */
    private static final String HOSTS_USER = "${LEDGER_TEST_USER:-1000:1000}";

    /** The services that keep data: none publishes a port. */
    private static final Set<String> DATA =
            Set.of("postgres", "kafka", "test-database", "stack-database", "stack-kafka");

    /** The role each service of the product logs in to the database as (ADR 176). */
    private static final Map<String, String> DATABASE_ROLES = Map.of(
            "api", "ledger_api",
            "worker", "ledger_worker",
            "simulator", "rail_simulator",
            "stack-api", "ledger_api",
            "stack-api-2", "ledger_api",
            "stack-worker", "ledger_worker",
            "stack-worker-webhooks", "ledger_worker",
            "stack-worker-reconciliation", "ledger_worker",
            "stack-simulator", "rail_simulator");

    private static Map<String, Map<String, Object>> services;

    @BeforeAll
    @SuppressWarnings("unchecked")
    static void read() throws IOException {
        Path file = Path.of(System.getProperty("ledger.tests.compose", "/compose/compose.yaml"));
        LoaderOptions options = new LoaderOptions();
        options.setMaxAliasesForCollections(1000);
        Map<String, Object> compose = new Yaml(options).load(Files.readString(file));
        services = new TreeMap<>((Map<String, Map<String, Object>>) compose.get("services"));
        assertThat(services).as("the services of " + file).hasSizeGreaterThan(30);
    }

    @Test
    void everyServiceOfTheProductRunsWithoutPrivilegesOnAReadOnlyFileSystem() {
        List<String> found = new ArrayList<>();
        services.forEach((name, service) -> {
            if (NOT_HARDENED.containsKey(name)) {
                return;
            }
            if (!Boolean.TRUE.equals(service.get("read_only"))) {
                found.add(name + ": its file system is not read-only");
            }
            if (!(service.get("tmpfs") instanceof List<?> tmpfs) || tmpfs.isEmpty()) {
                found.add(name + ": no temporary space of its own");
            }
            if (!List.of("ALL").equals(service.get("cap_drop"))) {
                found.add(name + ": it keeps capabilities (cap_drop " + service.get("cap_drop") + ")");
            }
            if (service.get("cap_add") != null) {
                found.add(name + ": it adds capabilities");
            }
            if (!(service.get("security_opt") instanceof List<?> options)
                    || !options.contains("no-new-privileges:true")) {
                found.add(name + ": it may gain privileges");
            }
            if (!(service.get("pids_limit") instanceof Integer limit) || limit <= 0) {
                found.add(name + ": no cap on its processes");
            }
            Object user = service.get("user");
            if (user == null
                    || user.toString().isBlank()
                    || user.toString().equals("root")
                    || user.toString().equals("0")
                    || user.toString().startsWith("0:")) {
                found.add(name + ": it does not name a user without privileges (" + user + ")");
            }
        });
        assertThat(found).isEmpty();
    }

    /**
     * The containers of the tests and the checks keep their images' defaults, but not their user: each runs as the host's
     * user, so that what it writes is the host's and it holds no privilege it does not need (ADR 177).
     */
    @Test
    void theTestsAndTheChecksRunAsTheHostsUser() {
        List<String> found = new ArrayList<>();
        services.forEach((name, service) -> {
            if ((name.startsWith("check-") || TOOLS.contains(name)) && !HOSTS_USER.equals(service.get("user"))) {
                found.add(name + ": " + service.get("user"));
            }
        });
        assertThat(found)
                .as("the containers of the tests and the checks that do not run as the host's user")
                .isEmpty();
    }

    @Test
    void everyNamedExceptionIsAServiceOfTheFile() {
        assertThat(services.keySet()).containsAll(NOT_HARDENED.keySet());
    }

    @Test
    void everyExceptionSaysWhyAndIsReviewedByItsDate() {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        NOT_HARDENED.forEach((name, kept) -> {
            assertThat(kept.reason()).as(name + "'s reason").isNotBlank();
            assertThat(kept.review()).as(name + "'s review date (ADR 182)").isAfterOrEqualTo(today);
        });
    }

    @Test
    void portsArePublishedOnTheLoopbackOnlyAndNoDataServicePublishesOne() {
        List<String> found = new ArrayList<>();
        services.forEach((name, service) -> {
            if (service.get("ports") instanceof List<?> ports) {
                for (Object port : ports) {
                    if (DATA.contains(name) || !port.toString().startsWith("127.0.0.1:")) {
                        found.add(name + " publishes " + port);
                    }
                }
            }
            if ("host".equals(service.get("network_mode"))) {
                found.add(name + " uses the host's network");
            }
        });
        assertThat(found).isEmpty();
        assertThat(DATA).allSatisfy(name -> assertThat(services).containsKey(name));
    }

    @Test
    @SuppressWarnings("unchecked")
    void eachServiceLogsInToTheDatabaseAsItsOwnRole() {
        Map<String, Object> roles = new TreeMap<>();
        services.forEach((name, service) -> {
            if (service.get("environment") instanceof Map<?, ?> environment
                    && environment.containsKey("SPRING_DATASOURCE_USERNAME")) {
                roles.put(name, ((Map<String, Object>) environment).get("SPRING_DATASOURCE_USERNAME"));
            }
        });
        assertThat(roles).as("the database roles of the services").containsExactlyInAnyOrderEntriesOf(DATABASE_ROLES);
    }

    @Test
    void everyDatabaseLogsItsErrorsWithoutTheirDetailOrTheirStatement() {
        Map<String, List<String>> databases = new TreeMap<>();
        services.forEach((name, service) -> {
            if (service.get("command") instanceof List<?> command
                    && !command.isEmpty()
                    && "postgres".equals(command.getFirst())) {
                databases.put(name, command.stream().map(String::valueOf).toList());
            }
        });
        assertThat(databases.keySet())
                .as("the databases of the file")
                .containsExactlyInAnyOrder("postgres", "test-database", "stack-database");
        databases.forEach((name, command) -> assertThat(command)
                .as(name + "'s command")
                .contains("log_error_verbosity=terse", "log_min_error_statement=panic"));
    }

    @Test
    void noContainerMountsDockersSocketRunsPrivilegedOrRestartsByItself() {
        List<String> found = new ArrayList<>();
        services.forEach((name, service) -> {
            if (service.get("volumes") instanceof List<?> volumes) {
                for (Object volume : volumes) {
                    if (volume.toString().contains("docker.sock")) {
                        found.add(name + " mounts " + volume);
                    }
                }
            }
            if (Boolean.TRUE.equals(service.get("privileged"))) {
                found.add(name + " runs privileged");
            }
            if (!"no".equals(service.get("restart"))) {
                found.add(name + " restarts: " + service.get("restart"));
            }
        });
        assertThat(found).isEmpty();
    }
}
