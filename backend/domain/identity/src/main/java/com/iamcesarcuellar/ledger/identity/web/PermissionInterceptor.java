package com.iamcesarcuellar.ledger.identity.web;

import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.PersonOnly;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import com.iamcesarcuellar.ledger.identity.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Arrays;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Checks the permission an operation declares before anything of the request's content is read (ADR 113): the body is
 * neither read nor validated, nor are its parameters converted, for a caller who may not do the operation. With a
 * session or with an API token alike, the order is: no credential, 401 (the security filter); not a member of the
 * organization, 404; without the permission the operation declares, 403; only then the content, 400 if it is not valid;
 * and the service checks again, where some requests also ask for more ({@link RequiresPermission#also}). An operation a
 * person does for themselves answers an API token 403 person-required at this same point.
 */
public class PermissionInterceptor implements HandlerInterceptor {

    private final ActiveOrganizationArgumentResolver organizations;

    public PermissionInterceptor(ActiveOrganizationArgumentResolver organizations) {
        this.organizations = organizations;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod method)) {
            return true;
        }
        if (method.hasMethodAnnotation(PersonOnly.class)) {
            CurrentUser.require();
            return true;
        }
        RequiresPermission required = method.getMethodAnnotation(RequiresPermission.class);
        if (required == null) {
            return true;
        }
        boolean scoped = Arrays.stream(method.getMethodParameters())
                .anyMatch(parameter -> parameter.getParameterType() == ActiveOrganization.class);
        if (scoped) {
            organizations.resolve(request).require(required.value());
        }
        return true;
    }
}
