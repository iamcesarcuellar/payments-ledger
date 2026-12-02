package com.iamcesarcuellar.ledger.simulator;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * How the simulated rail behaves ({@code rail}).
 *
 * @param externalParticipant the simulated participant that sends the test payments
 * @param transferTimeout how long a whole transfer may take: 20 seconds at most, settable lower
 * @param maxAmount the largest transfer, in minor units of COP
 * @param signingSecret the local root from which each participant's shared secret is derived; for local use only
 * @param signatureWindow how far a message's signing instant may be from now
 * @param connectTimeout how long to wait for a connection to a participant
 * @param participantHosts the hosts the rail delivers to: a participant's delivery address names one of them (ADR 170)
 */
@ConfigurationProperties("rail")
public record SimulatorProperties(
        String externalParticipant,
        Duration transferTimeout,
        Long maxAmount,
        String signingSecret,
        Duration signatureWindow,
        Duration connectTimeout,
        List<String> participantHosts) {

    private static final Duration LONGEST = Duration.ofSeconds(20);

    public SimulatorProperties {
        participantHosts = participantHosts == null
                ? List.of("api")
                : participantHosts.stream()
                        .map(host -> host.strip().toLowerCase(Locale.ROOT))
                        .filter(host -> !host.isEmpty())
                        .toList();
        externalParticipant = externalParticipant == null ? "900001" : externalParticipant;
        transferTimeout = transferTimeout == null ? LONGEST : transferTimeout;
        if (transferTimeout.compareTo(LONGEST) > 0 || transferTimeout.compareTo(Duration.ofSeconds(1)) < 0) {
            throw new IllegalStateException("rail.transfer-timeout is from 1 to 20 seconds");
        }
        maxAmount = maxAmount == null ? 1_211_000_000L : maxAmount;
        if (signingSecret == null || signingSecret.isBlank()) {
            throw new IllegalStateException("rail.signing-secret is required");
        }
        signatureWindow = signatureWindow == null ? Duration.ofSeconds(30) : signatureWindow;
        connectTimeout = connectTimeout == null ? Duration.ofSeconds(2) : connectTimeout;
    }

    /**
     * Whether the rail delivers to this address: http or https, without user information, on one of the hosts its
     * configuration names. The simulator calls the ledgers of its own stack, never an address a request chose.
     */
    public boolean deliversTo(String url) {
        try {
            URI address = new URI(url);
            String scheme = address.getScheme();
            return address.getHost() != null
                    && address.getRawUserInfo() == null
                    && ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                    && participantHosts.contains(address.getHost().toLowerCase(Locale.ROOT));
        } catch (URISyntaxException malformed) {
            return false;
        }
    }
}
