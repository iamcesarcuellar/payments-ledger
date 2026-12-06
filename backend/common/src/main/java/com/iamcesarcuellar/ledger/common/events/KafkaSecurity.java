package com.iamcesarcuellar.ledger.common.events;

import java.util.Map;

/**
 * How a service's Kafka clients reach the brokers (ADR 238): in the clear, as the local stacks' broker listens on a
 * network of its own, or over TLS with a user and a password (SCRAM-SHA-512), as a managed Kafka asks. Over TLS the
 * brokers' certificates are checked against the authorities the Java runtime trusts, and their names against the
 * addresses the clients connect to, as Kafka's clients do on their own.
 *
 * @param protocol {@value #PLAINTEXT}, the default, or {@value #SASL_SSL}
 * @param user     the user the clients log in as, with {@value #SASL_SSL} only
 * @param password its password, with {@value #SASL_SSL} only
 */
public record KafkaSecurity(String protocol, String user, String password) {

    /** In the clear, with no user. */
    public static final String PLAINTEXT = "PLAINTEXT";

    /** Over TLS, with a user and a password. */
    public static final String SASL_SSL = "SASL_SSL";

    /** In the clear, with no user: what a service does unless its configuration says otherwise. */
    public static final KafkaSecurity NONE = new KafkaSecurity(PLAINTEXT, null, null);

    public KafkaSecurity {
        protocol = protocol == null || protocol.isBlank() ? PLAINTEXT : protocol.strip();
        boolean named = user != null && !user.isBlank() && password != null && !password.isBlank();
        if (!PLAINTEXT.equals(protocol) && !SASL_SSL.equals(protocol)) {
            throw new IllegalStateException(
                    "Kafka is reached with " + PLAINTEXT + " or " + SASL_SSL + ", not with " + protocol);
        }
        if (SASL_SSL.equals(protocol) && !named) {
            throw new IllegalStateException("Kafka reached with " + SASL_SSL + " needs a user and a password");
        }
    }

    /** What each client adds to its own settings: nothing in the clear. */
    public Map<String, Object> clientSettings() {
        if (PLAINTEXT.equals(protocol)) {
            return Map.of();
        }
        return Map.of(
                "security.protocol",
                SASL_SSL,
                "sasl.mechanism",
                "SCRAM-SHA-512",
                "sasl.jaas.config",
                "org.apache.kafka.common.security.scram.ScramLoginModule required username=\"" + quoted(user)
                        + "\" password=\"" + quoted(password) + "\";");
    }

    /** A value between the double quotes of a login module's option. */
    private static String quoted(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /** Without the password. */
    @Override
    public String toString() {
        return "KafkaSecurity[protocol=" + protocol + ", user=" + user + "]";
    }
}
