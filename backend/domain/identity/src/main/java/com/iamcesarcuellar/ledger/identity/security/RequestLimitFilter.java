package com.iamcesarcuellar.ledger.identity.security;

import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.identity.AuthenticatedToken;
import com.iamcesarcuellar.ledger.identity.AuthenticatedUser;
import com.iamcesarcuellar.ledger.identity.Caller;
import com.iamcesarcuellar.ledger.identity.security.RequestLimits.Kind;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Counts each request against its credential, or against its origin when it carries none (ADR 161), once the credential
 * is known. A request over the limit is answered 429 too-many-requests, with the wait in Retry-After, and goes no
 * further.
 */
public class RequestLimitFilter extends OncePerRequestFilter {

    private final RequestLimits limits;
    private final ProblemSecurityHandlers problems;
    private final MeterRegistry meters;

    public RequestLimitFilter(RequestLimits limits, ProblemSecurityHandlers problems, MeterRegistry meters) {
        this.limits = limits;
        this.problems = problems;
        this.meters = meters;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Optional<Caller> caller = CurrentUser.caller();
        Kind kind;
        String key;
        if (caller.isPresent() && caller.get() instanceof AuthenticatedUser user) {
            kind = Kind.SESSION;
            key = user.credentialId().toString();
        } else if (caller.isPresent() && caller.get() instanceof AuthenticatedToken token) {
            kind = Kind.TOKEN;
            key = token.tokenId().toString();
        } else {
            kind = Kind.ORIGIN;
            key = request.getRemoteAddr();
        }
        Optional<Duration> wait = limits.take(kind, key);
        if (wait.isPresent()) {
            limited(meters, kind);
            problems.render(request, response, CommonProblems.tooManyRequests(wait.get(), detail(kind)));
            return;
        }
        chain.doFilter(request, response);
    }

    static String detail(Kind kind) {
        return switch (kind) {
            case SESSION -> "Too many requests with this session in a short time. Wait before trying again.";
            case TOKEN -> "Too many requests with this API token in a short time. Wait before trying again.";
            case ORIGIN -> "Too many requests from this address in a short time. Wait before trying again.";
        };
    }

    static void limited(MeterRegistry meters, Kind kind) {
        Counter.builder("ledger.identity.requests.limited")
                .description("Requests answered 429 by the limit of their credential or origin")
                .tag("kind", kind.name().toLowerCase(Locale.ROOT))
                .register(meters)
                .increment();
    }
}
