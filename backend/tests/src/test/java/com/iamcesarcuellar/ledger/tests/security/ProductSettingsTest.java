package com.iamcesarcuellar.ledger.tests.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

/**
 * The settings each service starts with, as its own application.yaml and the shared ledger-defaults.yaml set them. The
 * tests' application reads ledger-tests.yaml instead, so no test of behaviour sees these two files: this one keeps the
 * values a deployment starts with those that docs/security/controls.md names.
 */
@Tag("security")
class ProductSettingsTest {

    /** Each service's own settings, under their dotted names, by the service's name. */
    private static final Map<String, Map<String, String>> SERVICES = new TreeMap<>();

    /** The settings every service imports. */
    private static Map<String, String> defaults = Map.of();

    @BeforeAll
    static void read() throws IOException {
        ClassLoader loader = ProductSettingsTest.class.getClassLoader();
        for (URL file : Collections.list(loader.getResources("application.yaml"))) {
            Map<String, String> settings = flattened(file);
            SERVICES.put(settings.get("spring.application.name"), settings);
        }
        assertThat(SERVICES)
                .as("the services' own application.yaml")
                .containsOnlyKeys("ledger-api", "ledger-worker", "rail-simulator");
        URL shared = loader.getResource("ledger-defaults.yaml");
        assertThat(shared).as("ledger-defaults.yaml").isNotNull();
        defaults = flattened(shared);
    }

    @Test
    void everyServiceImportsTheSharedDefaults() {
        SERVICES.forEach((service, settings) -> assertThat(settings.get("spring.config.import"))
                .as(service)
                .isEqualTo("classpath:ledger-defaults.yaml"));
    }

    /**
     * The open health endpoint says up or down and nothing more (ADR 163), and each service opens only its own
     * endpoints: the worker's operations answer only with their token (ADR 178).
     */
    @Test
    void noServiceShowsMoreOfItsHealthThanUpOrDownNorOpensAnotherEndpoint() {
        assertThat(defaults.get("management.endpoint.health.show-components")).isEqualTo("never");
        Map<String, String> opened = Map.of(
                "ledger-api", "health,info",
                "ledger-worker", "health,info,events,seals,invariants",
                "rail-simulator", "health,info");
        SERVICES.forEach((service, settings) -> {
            assertThat(settings)
                    .as(service + " keeps the shared answer of its health")
                    .doesNotContainKey("management.endpoint.health.show-components");
            assertThat(settings.get("management.endpoint.health.show-details"))
                    .as(service)
                    .isEqualTo("never");
            assertThat(settings.get("management.endpoints.web.exposure.include"))
                    .as(service + "'s endpoints")
                    .isEqualTo(opened.get(service));
        });
    }

    /**
     * The address a request comes from is the one the server saw, unless a proxy the operator names says otherwise
     * (ADR 155, 161): the API believes nobody by default, and no other service reads a forwarded address at all.
     */
    @Test
    void onlyAProxyTheOperatorNamesIsBelieved() {
        SERVICES.forEach((service, settings) -> {
            if (service.equals("ledger-api")) {
                assertThat(settings.get("server.forward-headers-strategy")).isEqualTo("native");
                assertThat(settings.get("server.tomcat.remoteip.internal-proxies"))
                        .isEqualTo("${LEDGER_TRUSTED_PROXIES:}");
            } else {
                assertThat(settings).as(service).doesNotContainKeys("server.forward-headers-strategy");
                assertThat(settings.keySet()).as(service).noneMatch(name -> name.startsWith("server.tomcat.remoteip."));
            }
        });
    }

    /** The values the documents name for sessions, passwords, waits and limits (ADR 155 to 158, 161 to 163). */
    @Test
    void theApiStartsWithTheValuesTheDocumentsName() {
        Map<String, String> api = SERVICES.get("ledger-api");
        Map<String, String> named = new TreeMap<>(Map.ofEntries(
                Map.entry("ledger.identity.session.idle-timeout", "2h"),
                Map.entry("ledger.identity.session.absolute-timeout", "12h"),
                Map.entry("ledger.identity.session.cookie.secure", "true"),
                Map.entry("ledger.identity.passwords.min-length", "15"),
                Map.entry("ledger.identity.passwords.max-length", "128"),
                Map.entry("ledger.identity.sign-in.account-free-failures", "5"),
                Map.entry("ledger.identity.sign-in.origin-free-failures", "20"),
                Map.entry("ledger.identity.sign-in.first-wait", "PT30S"),
                Map.entry("ledger.identity.sign-in.longest-wait", "PT15M"),
                Map.entry("ledger.identity.registration.origin-free-attempts", "10"),
                Map.entry("ledger.identity.registration.first-wait", "PT1M"),
                Map.entry("ledger.identity.registration.longest-wait", "PT1H"),
                Map.entry("ledger.identity.registration.forget-after", "PT24H"),
                Map.entry("ledger.identity.rate-limits.session-capacity", "300"),
                Map.entry("ledger.identity.rate-limits.session-per-second", "20"),
                Map.entry("ledger.identity.rate-limits.token-capacity", "300"),
                Map.entry("ledger.identity.rate-limits.token-per-second", "20"),
                Map.entry("ledger.identity.rate-limits.origin-capacity", "60"),
                Map.entry("ledger.identity.rate-limits.origin-per-second", "1"),
                Map.entry("ledger.http.max-body-size", "1MB"),
                Map.entry("ledger.http.strict-transport.max-age", "P365D")));
        named.forEach((name, value) -> assertThat(api.get(name)).as(name).isEqualTo(value));
    }

    private static Map<String, String> flattened(URL file) throws IOException {
        try (InputStream stream = file.openStream()) {
            Map<String, String> settings = new TreeMap<>();
            Object document = new Yaml().load(stream);
            if (document instanceof Map<?, ?> root) {
                flatten("", root, settings);
            }
            return settings;
        }
    }

    private static void flatten(String prefix, Map<?, ?> node, Map<String, String> into) {
        node.forEach((key, value) -> {
            String name = prefix + key;
            if (value instanceof Map<?, ?> child) {
                flatten(name + ".", child, into);
            } else {
                into.put(name, String.valueOf(value));
            }
        });
    }
}
