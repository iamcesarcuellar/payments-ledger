package com.iamcesarcuellar.ledger.simulator;

import com.iamcesarcuellar.ledger.common.secrets.SecretBox;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * The simulator's own box of secrets (ADR 173), with keys of its own, never the ledger's: it seals its participants'
 * keys and its webhook receivers' secrets. Its keys come from {@code rail.secrets.keys}, written {@code id:value} and
 * separated by commas, and {@code rail.secrets.active-key} names the one that seals.
 */
@Configuration(proxyBeanMethods = false)
public class SimulatorSecrets {

    /** The place of a participant's sealed key, which its sealing names. */
    public static String participantKey(String reference) {
        return "rail.participants.signing_key:" + reference;
    }

    /** The place of a receiver's sealed secret, which its sealing names. */
    public static String receiverSecret(String name) {
        return "receiver.receivers.secret:" + name;
    }

    @Bean
    SecretBox simulatorSecretBox(Environment environment) {
        return SecretBox.of(
                SecretBox.parse(environment.getProperty("rail.secrets.keys")),
                environment.getProperty("rail.secrets.active-key"));
    }
}
