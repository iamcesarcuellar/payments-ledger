package com.iamcesarcuellar.ledger.identity.security;

import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.identity.AuthenticatedToken;
import com.iamcesarcuellar.ledger.identity.Caller;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authenticates each request with the first credential resolver that recognises it: the API token, then the session.
 * Requests without a credential continue anonymously and the authorization rules decide what they reach; a request whose
 * API token is not valid is answered 401 at once. Each request is counted by the kind of credential it carried.
 */
public class CredentialAuthenticationFilter extends OncePerRequestFilter {

    private final List<CredentialResolver> resolvers;
    private final ProblemSecurityHandlers problems;
    private final RequestLimits limits;
    private final MeterRegistry meters;
    private final SecurityContextHolderStrategy contexts = SecurityContextHolder.getContextHolderStrategy();

    public CredentialAuthenticationFilter(
            List<CredentialResolver> resolvers,
            ProblemSecurityHandlers problems,
            RequestLimits limits,
            MeterRegistry meters) {
        this.resolvers = List.copyOf(resolvers);
        this.problems = problems;
        this.limits = limits;
        this.meters = meters;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String credential = "none";
        try {
            for (CredentialResolver resolver : resolvers) {
                Optional<Caller> caller = resolver.resolve(request, response);
                if (caller.isPresent()) {
                    SecurityContext context = contexts.createEmptyContext();
                    context.setAuthentication(new CredentialAuthenticationToken(caller.get()));
                    contexts.setContext(context);
                    credential = caller.get() instanceof AuthenticatedToken ? "token" : "session";
                    break;
                }
            }
        } catch (InvalidTokenException rejected) {
            count("token_invalid");
            contexts.clearContext();
            // A token that is not valid counts against its origin as a request without a credential does (ADR 161):
            // guessing tokens costs the same as any anonymous request.
            Optional<Duration> wait = limits.take(RequestLimits.Kind.ORIGIN, request.getRemoteAddr());
            if (wait.isPresent()) {
                RequestLimitFilter.limited(meters, RequestLimits.Kind.ORIGIN);
                problems.render(
                        request,
                        response,
                        CommonProblems.tooManyRequests(
                                wait.get(), RequestLimitFilter.detail(RequestLimits.Kind.ORIGIN)));
                return;
            }
            problems.commence(request, response, rejected);
            return;
        }
        count(credential);
        chain.doFilter(request, response);
    }

    private void count(String credential) {
        Counter.builder("ledger.identity.requests")
                .description(
                        "Requests to the API, by the kind of credential they carried: session, token, token_invalid "
                                + "or none")
                .tag("credential", credential)
                .register(meters)
                .increment();
    }
}
