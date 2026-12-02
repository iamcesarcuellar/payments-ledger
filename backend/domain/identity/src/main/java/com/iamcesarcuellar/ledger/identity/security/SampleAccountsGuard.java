package com.iamcesarcuellar.ledger.identity.security;

import com.iamcesarcuellar.ledger.common.environment.ExampleSecretsGuard;
import java.util.List;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Refuses to start the API outside a local stack or the tests while a sample account of the demo exists (ADR 160): the
 * password of those accounts is published in the repository, so whoever reads it could sign in. The demo loads them
 * only into a local stack.
 */
@Component
public class SampleAccountsGuard implements SmartInitializingSingleton {

    /** The demo's people, every one with the published password. */
    public static final List<String> SAMPLE_ACCOUNTS =
            List.of("demo@example.com", "admin@example.com", "operator@example.com", "viewer@example.com");

    private final JdbcClient jdbc;
    private final String environment;

    public SampleAccountsGuard(
            JdbcClient jdbc, @Value("${" + ExampleSecretsGuard.ENVIRONMENT + ":}") String environment) {
        this.jdbc = jdbc;
        this.environment = environment;
    }

    @Override
    public void afterSingletonsInstantiated() {
        if (ExampleSecretsGuard.examplesAllowed(environment)) {
            return;
        }
        long samples = jdbc.sql("SELECT count(*) FROM identity.users WHERE email IN (:emails)")
                .param("emails", SAMPLE_ACCOUNTS)
                .query(Long.class)
                .single();
        if (samples > 0) {
            throw new IllegalStateException("The API does not start outside a local stack while the demo's sample "
                    + "accounts exist: their password is published. Remove them, or run it as a local stack.");
        }
    }

    /** Whether this service runs on a local stack, where the demo's sample accounts may exist. */
    public static boolean localStack(String environment) {
        return environment != null && environment.strip().equalsIgnoreCase("local");
    }
}
