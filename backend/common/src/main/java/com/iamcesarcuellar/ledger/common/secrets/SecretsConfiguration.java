package com.iamcesarcuellar.ledger.common.secrets;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * The ledger's box of secrets (ADR 173): its keys come from {@code ledger.secrets.keys}, written {@code id:value} and
 * separated by commas, and {@code ledger.secrets.active-key} names the one that seals. A service without them does not
 * start. The simulator has a box of its own, with keys of its own.
 */
@Configuration(proxyBeanMethods = false)
public class SecretsConfiguration {

    @Bean
    SecretBox secretBox(Environment environment) {
        return SecretBox.of(
                SecretBox.parse(environment.getProperty("ledger.secrets.keys")),
                environment.getProperty("ledger.secrets.active-key"));
    }
}
