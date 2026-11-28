package com.iamcesarcuellar.ledger.identity.web;

import com.iamcesarcuellar.ledger.identity.internal.MembershipService;
import java.util.List;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** The active organization of each request, and the permission each operation declares, checked before its content. */
@Configuration(proxyBeanMethods = false)
public class IdentityWebConfiguration implements WebMvcConfigurer {

    private final ActiveOrganizationArgumentResolver organizations;

    public IdentityWebConfiguration(MembershipService memberships) {
        this.organizations = new ActiveOrganizationArgumentResolver(memberships);
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(organizations);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new PermissionInterceptor(organizations)).addPathPatterns("/api/**");
    }
}
