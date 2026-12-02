package com.iamcesarcuellar.ledger.tests.security;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.iamcesarcuellar.ledger.common.environment.ExampleSecretsGuard;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

/**
 * The repository publishes example secrets for its local stack and its tests, each ending in {@code -local-only},
 * {@code -test-only} or {@code -tests-only}. Every Java service checks its settings before it starts (ADR 160): where
 * {@code ledger.environment} is not {@code local} or {@code test}, one of them in a password, a secret or a key stops
 * the start, naming the setting and never its value.
 */
@Tag("security")
class ExampleSecretsTest {

    /** Settings of a service with nothing from the machine the tests run on. */
    private static ConfigurableEnvironment settings(Map<String, Object> values) {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        environment.getPropertySources().addFirst(new MapPropertySource("settings", values));
        return environment;
    }

    private static void start(ConfigurableEnvironment environment) {
        new ExampleSecretsGuard().postProcessEnvironment(environment, new SpringApplication());
    }

    /** The settings of the local stack, as compose gives them, in that environment. */
    private static Map<String, Object> localStackIn(String environment) {
        Map<String, Object> values = new HashMap<>();
        if (environment != null) {
            values.put(ExampleSecretsGuard.ENVIRONMENT, environment);
        }
        values.put("SPRING_DATASOURCE_PASSWORD", "ledger-local-only");
        values.put("LEDGER_RAIL_SIGNING_SECRET", "rail-signing-local-only");
        values.put("ledger.rail.simulator.signing-secret", "${LEDGER_RAIL_SIGNING_SECRET}");
        values.put("spring.datasource.username", "ledger");
        return values;
    }

    @Test
    void outsideTheLocalStackTheExampleSecretsStopTheStartAndOnlyTheirSettingsAreNamed() {
        assertThatThrownBy(() -> start(settings(localStackIn("production"))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SPRING_DATASOURCE_PASSWORD")
                .hasMessageContaining("LEDGER_RAIL_SIGNING_SECRET")
                .hasMessageContaining("ledger.rail.simulator.signing-secret")
                .hasMessageNotContaining("spring.datasource.username")
                .hasMessageNotContaining("local-only");
    }

    @Test
    void aServiceThatNamesNoEnvironmentIsNotTheLocalStack() {
        assertThatThrownBy(() -> start(settings(localStackIn(null)))).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void theTestsExamplesAreRecognisedToo() {
        assertThatThrownBy(() -> start(settings(Map.of(
                        ExampleSecretsGuard.ENVIRONMENT,
                        "staging",
                        "LEDGER_TEST_DATABASE_PASSWORD",
                        "ledger-test-only",
                        "ledger.rail.simulator.signing-secret",
                        "rail-signing-tests-only"))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("LEDGER_TEST_DATABASE_PASSWORD")
                .hasMessageContaining("ledger.rail.simulator.signing-secret");
    }

    @Test
    void theLocalStackAndTheTestsStartWithTheExamples() {
        assertThatCode(() -> start(settings(localStackIn("local")))).doesNotThrowAnyException();
        assertThatCode(() -> start(settings(localStackIn("test")))).doesNotThrowAnyException();
    }

    @Test
    void ownSecretsStartAnywhere() {
        assertThatCode(() -> start(settings(Map.of(
                        ExampleSecretsGuard.ENVIRONMENT,
                        "production",
                        "SPRING_DATASOURCE_PASSWORD",
                        "an operator's own database password",
                        "LEDGER_RAIL_SIGNING_SECRET",
                        "an operator's own signing secret"))))
                .doesNotThrowAnyException();
    }
}
