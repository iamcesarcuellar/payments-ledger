package com.iamcesarcuellar.ledger.identity.web;

import com.iamcesarcuellar.ledger.identity.internal.MembershipService;
import java.util.List;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration(proxyBeanMethods = false)
public class IdentityWebConfiguration implements WebMvcConfigurer {

    private final MembershipService memberships;

    public IdentityWebConfiguration(MembershipService memberships) {
        this.memberships = memberships;
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(new ActiveOrganizationArgumentResolver(memberships));
    }
}
