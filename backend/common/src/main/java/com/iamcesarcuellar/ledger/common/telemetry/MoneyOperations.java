package com.iamcesarcuellar.ledger.common.telemetry;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

/**
 * The operations that move money, by their route and method, as the objectives of availability and time measure them
 * (ADR 209): recording, reversing and holding money, capturing and releasing a hold, refunding and returning a payment,
 * asking for and cancelling a payout, and the rail's two messages, an incoming payment and the status of one sent. Each
 * is a POST; the lists that share a route are reads, outside the objectives. The same routes are written in the
 * objectives' rules (deploy/observability/rules/objectives.yaml) and in the collector's sampling
 * (deploy/observability/otelcol.yaml), and ObservabilityAsCodeTest keeps the three alike. A request to one of them that
 * ends before its controller is chosen, refused at the door, keeps the route it was sent to (TelemetryConfiguration).
 */
public final class MoneyOperations {

    /** The name of the server's measurement under the OpenTelemetry conventions. */
    public static final String SERVER_DURATION = "http.server.request.duration";

    /** The method of every operation that moves money. */
    public static final String METHOD = "POST";

    public static final Set<String> ROUTES = Set.of(
            "/api/v1/entries",
            "/api/v1/entries/{entryId}/reverse",
            "/api/v1/holds",
            "/api/v1/holds/{holdId}/capture",
            "/api/v1/holds/{holdId}/release",
            "/api/v1/payments/{paymentId}/refunds",
            "/api/v1/payments/{paymentId}/return",
            "/api/v1/payouts",
            "/api/v1/payouts/{payoutId}/cancel",
            "/rail/v1/transfers",
            "/rail/v1/status-reports");

    /** The upper bounds of the buckets, in seconds; the objective's threshold, half a second, is one of them. */
    public static final List<Double> BUCKETS = List.of(0.05, 0.1, 0.25, 0.5, 1.0, 2.5, 5.0);

    /** The routes as patterns, to find the route of a request that ended before its controller was chosen. */
    private static final List<PathPattern> PATTERNS = ROUTES.stream()
            .sorted()
            .map(PathPatternParser.defaultInstance::parse)
            .toList();

    private MoneyOperations() {}

    /**
     * The route of the operation that moves money a request was sent to, from its method and its path within the
     * application; none for any other request.
     */
    static Optional<String> routeOf(String method, String path) {
        if (!METHOD.equals(method) || path == null) {
            return Optional.empty();
        }
        PathContainer sent = PathContainer.parsePath(path);
        return PATTERNS.stream()
                .filter(pattern -> pattern.matches(sent))
                .map(PathPattern::getPatternString)
                .findFirst();
    }

    static double[] bucketsInNanoseconds() {
        return BUCKETS.stream()
                .mapToDouble(
                        seconds -> Duration.ofMillis(Math.round(seconds * 1000)).toNanos())
                .toArray();
    }
}
