package com.iamcesarcuellar.ledger.identity.security;

import com.iamcesarcuellar.ledger.identity.AuthenticatedUser;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Optional;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextHolderStrategy;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authenticates each request with the first credential resolver that recognises it. Requests
 * without a valid credential continue anonymously; the authorization rules decide what they reach.
 */
public class CredentialAuthenticationFilter extends OncePerRequestFilter {

    private final List<CredentialResolver> resolvers;
    private final SecurityContextHolderStrategy contexts = SecurityContextHolder.getContextHolderStrategy();

    public CredentialAuthenticationFilter(List<CredentialResolver> resolvers) {
        this.resolvers = List.copyOf(resolvers);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        for (CredentialResolver resolver : resolvers) {
            Optional<AuthenticatedUser> user = resolver.resolve(request, response);
            if (user.isPresent()) {
                SecurityContext context = contexts.createEmptyContext();
                context.setAuthentication(new CredentialAuthenticationToken(user.get()));
                contexts.setContext(context);
                break;
            }
        }
        chain.doFilter(request, response);
    }
}
