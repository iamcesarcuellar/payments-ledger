package com.iamcesarcuellar.ledger.identity.security;

import com.iamcesarcuellar.ledger.identity.IdentityProperties;
import com.iamcesarcuellar.ledger.identity.internal.IdentityUserDetailsService;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.web.servlet.HandlerExceptionResolver;

/** The building blocks of request security. The filter chain itself is assembled by the API service. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(IdentityProperties.class)
public class IdentitySecurityConfiguration {

    /** Spring Security's recommended encoder: bcrypt today, upgraded on sign-in when the default changes. */
    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    AuthenticationManager authenticationManager(IdentityUserDetailsService users, PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(users);
        provider.setPasswordEncoder(passwordEncoder);
        provider.setUserDetailsPasswordService(users);
        return new ProviderManager(provider);
    }

    /**
     * Double-submit CSRF protection: the token travels in a cookie the panel can read and comes back
     * in the X-XSRF-TOKEN header. SameSite=Strict, and Secure everywhere but the local HTTP stack.
     */
    @Bean
    CookieCsrfTokenRepository csrfTokenRepository(IdentityProperties properties) {
        boolean secure = properties.session().cookie().secure();
        CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repository.setCookiePath("/");
        repository.setCookieCustomizer(cookie -> cookie.sameSite("Strict").secure(secure));
        return repository;
    }

    @Bean
    ProblemSecurityHandlers problemSecurityHandlers(
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver handlerExceptionResolver) {
        return new ProblemSecurityHandlers(handlerExceptionResolver);
    }
}
