package com.iamcesarcuellar.ledger.payments.rail.simulator;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Where the simulated rail is and how the ledger talks to it ({@code ledger.payments.rail}).
 *
 * @param url the rail's base address, as the ledger's services reach it
 * @param inboundUrl where the rail delivers messages for the ledger's participants: the API's rail endpoints
 * @param signingSecret the local root from which every participant's shared secret is derived (ADR 42); the
 *        local stack's value comes from compose and is for local use only
 * @param signatureWindow how far a message's signing instant may be from now before it is refused as a replay
 * @param connectTimeout how long to wait for a connection to the rail
 * @param readTimeout how long to wait for the rail's answer before taking it as no answer
 */
@ConfigurationProperties("ledger.payments.rail")
public record RailProperties(
        String url,
        String inboundUrl,
        String signingSecret,
        Duration signatureWindow,
        Duration connectTimeout,
        Duration readTimeout) {

    public RailProperties {
        url = url == null ? "http://localhost:8702" : url;
        inboundUrl = inboundUrl == null ? "http://localhost:8700/rail/v1" : inboundUrl;
        if (signingSecret == null || signingSecret.isBlank()) {
            throw new IllegalStateException("ledger.payments.rail.signing-secret is required");
        }
        signatureWindow = signatureWindow == null ? Duration.ofSeconds(30) : signatureWindow;
        connectTimeout = connectTimeout == null ? Duration.ofSeconds(2) : connectTimeout;
        readTimeout = readTimeout == null ? Duration.ofSeconds(10) : readTimeout;
    }
}
