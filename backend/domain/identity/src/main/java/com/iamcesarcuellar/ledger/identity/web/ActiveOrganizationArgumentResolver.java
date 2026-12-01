package com.iamcesarcuellar.ledger.identity.web;

import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.AuthenticatedToken;
import com.iamcesarcuellar.ledger.identity.Caller;
import com.iamcesarcuellar.ledger.identity.IdentityProblems;
import com.iamcesarcuellar.ledger.identity.Role;
import com.iamcesarcuellar.ledger.identity.internal.MembershipService;
import com.iamcesarcuellar.ledger.identity.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.core.MethodParameter;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/**
 * Resolves the {@link ActiveOrganization} of a request from the {@value #HEADER} header. A person who is not a member
 * gets the same 404 as for an organization that does not exist. An API token acts only within its own organization: the
 * header may be left out, and any other organization is answered with that same 404 (ADR 101). The permission check
 * that runs before the request's content is read resolves it first (ADR 113) and leaves it in the request, so it is
 * resolved once.
 */
public class ActiveOrganizationArgumentResolver implements HandlerMethodArgumentResolver {

    public static final String HEADER = "Organization-Id";

    /** The request attribute that keeps the active organization once resolved. */
    static final String ATTRIBUTE = ActiveOrganization.class.getName();

    private final MembershipService memberships;

    public ActiveOrganizationArgumentResolver(MembershipService memberships) {
        this.memberships = memberships;
    }

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return ActiveOrganization.class.equals(parameter.getParameterType());
    }

    @Override
    public ActiveOrganization resolveArgument(
            MethodParameter parameter,
            ModelAndViewContainer mavContainer,
            NativeWebRequest webRequest,
            WebDataBinderFactory binderFactory) {
        HttpServletRequest request = webRequest.getNativeRequest(HttpServletRequest.class);
        return request == null ? resolve(webRequest.getHeader(HEADER)) : resolve(request);
    }

    /** The active organization of the request, resolved once and kept in it. */
    ActiveOrganization resolve(HttpServletRequest request) {
        if (request.getAttribute(ATTRIBUTE) instanceof ActiveOrganization resolved) {
            return resolved;
        }
        ActiveOrganization active = resolve(request.getHeader(HEADER));
        request.setAttribute(ATTRIBUTE, active);
        return active;
    }

    private ActiveOrganization resolve(String header) {
        Caller caller = CurrentUser.requireCaller();
        if (caller instanceof AuthenticatedToken token) {
            if (header != null
                    && !header.isBlank()
                    && !token.organizationId().toString().equalsIgnoreCase(header.strip())) {
                throw IdentityProblems.organizationNotFound();
            }
            return ActiveOrganization.token(
                    token.organizationId(), token.tokenId(), token.creatorRole(), token.scopes());
        }
        if (header == null || header.isBlank()) {
            throw IdentityProblems.organizationRequired();
        }
        UUID organizationId;
        try {
            organizationId = UUID.fromString(header.strip());
        } catch (IllegalArgumentException malformed) {
            throw IdentityProblems.organizationNotFound();
        }
        Role role = memberships
                .roleOf(organizationId, caller.actorId())
                .orElseThrow(IdentityProblems::organizationNotFound);
        return ActiveOrganization.person(organizationId, caller.actorId(), role);
    }
}
