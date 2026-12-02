package com.iamcesarcuellar.ledger.common.environment;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.PropertySource;

/**
 * Refuses to start a service outside a local stack or the tests while one of its passwords, secrets, tokens or keys is
 * still an example the repository publishes (ADR 160). Every example value of the repository says what it is for: it
 * ends in {@code local-only}, {@code test-only} or {@code tests-only}, or it is one of the example keys listed here.
 * Where the service runs is told by {@code ledger.environment}: {@code local} on the local stacks, {@code test} in the
 * tests; anything else, or nothing, is taken as a real environment. The check runs once the configuration is read and before any bean exists, so a service
 * that would start with an example secret does nothing at all. The message names the settings, never their values.
 */
public final class ExampleSecretsGuard implements EnvironmentPostProcessor, Ordered {

    /** The setting that says where the service runs. */
    public static final String ENVIRONMENT = "ledger.environment";

    /** The environments where example secrets are allowed: the local stacks and the tests. */
    public static final Set<String> EXAMPLES_ALLOWED = Set.of("local", "test");

    /**
     * Example keys the repository publishes, in the form they are configured: the 32 bytes of each say what it is for
     * (ADR 173).
     */
    static final Set<String> EXAMPLE_VALUES = Set.of(
            "bG9jYWwtb25seS1leGFtcGxlLWtleS1vZi1sZWRnZXI=",
            "bG9jYWwtb25seS1leGFtcGxlLWtleS1vZi1hLXJhaWw=",
            "dGVzdHMtb25seS1leGFtcGxlLWtleS1vZi1sZWRnZXI=",
            "dGVzdHMtb25seS1leGFtcGxlLWtleS1vZi1hLXJhaWw=");

    private static final Pattern SECRET_SETTING =
            Pattern.compile("(?i).*(password|secret|token|keys?|keys\\[\\d+]\\.value)$");

    /** How a setting that lists keys separates them, and each key's identifier from its value. */
    private static final Pattern KEY_LIST_SEPARATOR = Pattern.compile("[,:\\s]+");

    /** How every example value of the repository ends. */
    private static final Pattern EXAMPLE_MARK = Pattern.compile(".*(local|tests?)-only");

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if (examplesAllowed(environment.getProperty(ENVIRONMENT))) {
            return;
        }
        List<String> settings = examplesIn(environment);
        if (!settings.isEmpty()) {
            throw new IllegalStateException("This service does not start with the example secrets of the repository "
                    + "outside a local stack (" + ENVIRONMENT + " is not local): set your own value for "
                    + String.join(", ", settings) + ".");
        }
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE;
    }

    /** Whether the named environment may keep the repository's example secrets. */
    public static boolean examplesAllowed(String environment) {
        return environment != null
                && EXAMPLES_ALLOWED.contains(environment.strip().toLowerCase(Locale.ROOT));
    }

    /** The settings whose value is one of the repository's examples, in order. */
    static List<String> examplesIn(ConfigurableEnvironment environment) {
        Set<String> found = new TreeSet<>();
        for (PropertySource<?> source : environment.getPropertySources()) {
            if (source instanceof EnumerablePropertySource<?> enumerable) {
                for (String name : enumerable.getPropertyNames()) {
                    if (SECRET_SETTING.matcher(name).matches()) {
                        Object value = enumerable.getProperty(name);
                        if (value != null && isExample(resolved(environment, value.toString()))) {
                            found.add(name);
                        }
                    }
                }
            }
        }
        return new ArrayList<>(found);
    }

    /** Whether the value is one of the repository's examples, or a list of keys that holds one. */
    public static boolean isExample(String value) {
        if (value == null) {
            return false;
        }
        return EXAMPLE_MARK.matcher(value.strip().toLowerCase(Locale.ROOT)).matches()
                || EXAMPLE_VALUES.contains(value.strip())
                || KEY_LIST_SEPARATOR.splitAsStream(value.strip()).anyMatch(EXAMPLE_VALUES::contains);
    }

    /**
     * For a program that reads its secrets without Spring, as the migration jobs do: refuses, outside a local stack or
     * the tests, when one of the named settings holds an example. The message names the settings, never their values.
     */
    public static void refuseExamples(String environment, Map<String, String> settings) {
        if (examplesAllowed(environment)) {
            return;
        }
        List<String> found = settings.entrySet().stream()
                .filter(setting -> isExample(setting.getValue()))
                .map(Map.Entry::getKey)
                .sorted()
                .toList();
        if (!found.isEmpty()) {
            throw new IllegalStateException("This program does not run with the example secrets of the repository "
                    + "outside a local stack (LEDGER_ENVIRONMENT is not local): set your own value for "
                    + String.join(", ", found) + ".");
        }
    }

    private static String resolved(ConfigurableEnvironment environment, String value) {
        try {
            return environment.resolvePlaceholders(value);
        } catch (IllegalArgumentException unresolvable) {
            return value;
        }
    }
}
