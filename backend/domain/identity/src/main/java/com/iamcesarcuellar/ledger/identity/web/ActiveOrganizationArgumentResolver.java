package com.iamcesarcuellar.ledger.identity.web;

import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.AuthenticatedUser;
import com.iamcesarcuellar.ledger.identity.IdentityProblems;
import com.iamcesarcuellar.ledger.identity.Role;
import com.iamcesarcuellar.ledger.identity.internal.MembershipService;
import com.iamcesarcuellar.ledger.identity.security.CurrentUser;
import java.util.UUID;
import org.springframework.core.MethodParameter;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/**
 * Resolves the {@link ActiveOrganization} of a request from the {@value #HEADER} header. A caller
 * who is not a member gets the same 404 as for an organization that does not exist.
 */
public class ActiveOrganizationArgumentResolver implements HandlerMethodArgumentResolver {

    public static final String HEADER = "Organization-Id";

    private final MembershipService memberships;

    public ActiveOrganizationArgumentResolver(MembershipService memberships) {
        this.memberships = memberships;
    }

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return ActiveOrganization.class.equals(parameter.getParameterType());
    }

    @Override
    public ActiveOrganization resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
            NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
        AuthenticatedUser user = CurrentUser.require();
        String header = webRequest.getHeader(HEADER);
        if (header == null || header.isBlank()) {
            throw IdentityProblems.organizationRequired();
        }
        UUID organizationId;
        try {
            organizationId = UUID.fromString(header.strip());
        } catch (IllegalArgumentException malformed) {
            throw IdentityProblems.organizationNotFound();
        }
        Role role = memberships.roleOf(organizationId, user.userId())
                .orElseThrow(IdentityProblems::organizationNotFound);
        return new ActiveOrganization(organizationId, user.userId(), role);
    }
}
