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
 * {@code -test-only} or {@code -tests-only}, but for the example keys of the boxes of secrets, in Base64, which the guard
 * lists by their values. Every Java service checks its settings before it starts (ADR 160): where
 * {@code ledger.environment} is not {@code local} or {@code test}, one of them in a password, a secret, a key or a token
 * stops the start, naming the setting and never its value; the migration jobs check theirs alike.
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
        values.put("SPRING_DATASOURCE_PASSWORD", "worker-database-local-only");
        values.put("LEDGER_SECRETS_KEYS", "local-1:" + LOCAL_KEY);
        values.put("ledger.secrets.keys", "${LEDGER_SECRETS_KEYS}");
        values.put("LEDGER_WORKER_OPERATIONSTOKEN", "worker-operations-local-only");
        values.put("ledger.worker.operations-token", "${LEDGER_WORKER_OPERATIONSTOKEN}");
        values.put("spring.datasource.username", "ledger_worker");
        return values;
    }

    /** The local stack's example key of the ledger's box of secrets (ADR 173). */
    private static final String LOCAL_KEY = "bG9jYWwtb25seS1leGFtcGxlLWtleS1vZi1sZWRnZXI=";

    @Test
    void outsideTheLocalStackTheExampleSecretsStopTheStartAndOnlyTheirSettingsAreNamed() {
        assertThatThrownBy(() -> start(settings(localStackIn("production"))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SPRING_DATASOURCE_PASSWORD")
                .hasMessageContaining("LEDGER_SECRETS_KEYS")
                .hasMessageContaining("ledger.secrets.keys")
                .hasMessageContaining("LEDGER_WORKER_OPERATIONSTOKEN")
                .hasMessageContaining("ledger.worker.operations-token")
                .hasMessageNotContaining("spring.datasource.username")
                .hasMessageNotContaining("local-only")
                .hasMessageNotContaining(LOCAL_KEY);
    }

    @Test
    void theMigrationJobsRefuseTheExamplesOutsideTheLocalStack() {
        Map<String, String> job = Map.of(
                "LEDGER_DB_ADMIN_PASSWORD", "ledger-local-only",
                "LEDGER_SECRETS_KEYS", "old-1:an-operators-own-key,local-1:" + LOCAL_KEY,
                "LEDGER_RAIL_SIGNING_SECRET", "rail-signing-local-only",
                "LEDGER_DB_API_PASSWORD", "an operator's own password");
        assertThatThrownBy(() -> ExampleSecretsGuard.refuseExamples("production", job))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("LEDGER_DB_ADMIN_PASSWORD")
                .hasMessageContaining("LEDGER_SECRETS_KEYS")
                .hasMessageContaining("LEDGER_RAIL_SIGNING_SECRET")
                .hasMessageNotContaining("LEDGER_DB_API_PASSWORD")
                .hasMessageNotContaining("local-only")
                .hasMessageNotContaining(LOCAL_KEY);
        assertThatCode(() -> ExampleSecretsGuard.refuseExamples("local", job)).doesNotThrowAnyException();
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
                        "ledger.worker.operations-token",
                        "worker-operations-tests-only"))))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("LEDGER_TEST_DATABASE_PASSWORD")
                .hasMessageContaining("ledger.worker.operations-token");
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
                        "LEDGER_WORKER_OPERATIONSTOKEN",
                        "an operator's own operations token"))))
                .doesNotThrowAnyException();
    }
}
