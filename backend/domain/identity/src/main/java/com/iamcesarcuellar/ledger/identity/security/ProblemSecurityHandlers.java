package com.iamcesarcuellar.ledger.identity.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Hands authentication and authorization failures from the filter chain to Spring MVC, so they are
 * rendered by {@link SecurityProblemHandler} exactly like failures raised inside a handler.
 */
public class ProblemSecurityHandlers implements AuthenticationEntryPoint, AccessDeniedHandler {

    private final HandlerExceptionResolver resolver;

    public ProblemSecurityHandlers(HandlerExceptionResolver resolver) {
        this.resolver = resolver;
    }

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException ex)
            throws IOException {
        if (resolver.resolveException(request, response, null, ex) == null) {
            response.sendError(HttpServletResponse.SC_UNAUTHORIZED);
        }
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException ex)
            throws IOException {
        if (resolver.resolveException(request, response, null, ex) == null) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
        }
    }

    /** Renders a problem a filter raises, such as a limit reached, exactly as a handler's own problem is rendered. */
    public void render(HttpServletRequest request, HttpServletResponse response, ErrorResponseException problem)
            throws IOException {
        if (resolver.resolveException(request, response, null, problem) == null) {
            response.sendError(problem.getStatusCode().value());
        }
    }
}
