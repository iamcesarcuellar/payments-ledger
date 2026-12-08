package com.iamcesarcuellar.rehearsal;

import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

/**
 * The fault of a broken version in the rehearsal of the changes of version (make test-versions, ADR 233), which the
 * rehearsal's agent brings onto the API's class path. LEDGER_REHEARSAL_FAULT says which:
 *
 * <ul>
 *   <li>{@code slow}: every write of the API waits a second before it is handled, so that the latency of the operations
 *       that move money breaks its objective from the first request, the checks' test traffic included;
 *   <li>{@code entrance}: every write that arrives through the entrance, over HTTPS, is answered 503 at once, so that the
 *       version passes the analysis before the switch, whose test traffic arrives over the cluster's own HTTP, and
 *       breaks the availability of the operations that move money as soon as the entrance's traffic reaches it;
 *   <li>{@code acks}: the relay's producer waits for one broker's confirmation only, which the agent changes in its code
 *       ({@link FaultAgent}), for the chaos's bite of that name;
 *   <li>{@code none}: no fault, for a good version that only brings a migration of its own.
 * </ul>
 *
 * <p>It refuses to start anywhere but in a local environment: the service then does not start at all.
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class FaultConfiguration {

    private static final Logger LOG = LoggerFactory.getLogger(FaultConfiguration.class);

    private static final Duration DELAY = Duration.ofSeconds(1);

    /**
     * The fault, as a filter on every request.
     *
     * @param environment the service's settings: its environment's name and the fault's
     * @return the filter of the fault switched on, or one that lets every request through
     */
    @Bean
    Filter rehearsalFault(Environment environment) {
        if (!"local".equals(environment.getProperty("ledger.environment"))) {
            throw new IllegalStateException("The rehearsal's fault runs only in a local environment (ADR 233)");
        }
        String fault = environment.getProperty("LEDGER_REHEARSAL_FAULT", "none").toLowerCase(Locale.ROOT);
        LOG.warn("The rehearsal's fault of this version: {}", fault);
        return switch (fault) {
            case "slow" -> (request, response, chain) -> {
                if (isWrite(request)) {
                    pause();
                }
                chain.doFilter(request, response);
            };
            case "entrance" -> (request, response, chain) -> {
                if (isWrite(request) && request.isSecure()) {
                    ((HttpServletResponse) response).sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
                    return;
                }
                chain.doFilter(request, response);
            };
            case "acks", "none" -> FaultConfiguration::through;
            default -> throw new IllegalStateException(
                    "LEDGER_REHEARSAL_FAULT is slow, entrance, acks or none, not " + fault);
        };
    }

    private static boolean isWrite(ServletRequest request) {
        HttpServletRequest http = (HttpServletRequest) request;
        return "POST".equals(http.getMethod()) && http.getRequestURI().startsWith("/api/");
    }

    private static void pause() throws ServletException {
        try {
            Thread.sleep(DELAY);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new ServletException("Interrupted while the rehearsal's fault held a request", interrupted);
        }
    }

    private static void through(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        chain.doFilter(request, response);
    }
}
