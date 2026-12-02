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
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.web.servlet.HandlerExceptionResolver;

/** The building blocks of request security. The filter chain itself is assembled by the API service. */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(IdentityProperties.class)
public class IdentitySecurityConfiguration {

    /** The CSRF cookie's name, prefixed with {@code __Host-} when cookies are Secure. */
    public static final String CSRF_COOKIE = "XSRF-TOKEN";

    /** Argon2id for new passwords, bcrypt still verified and upgraded on sign-in, a few hashes at once (ADR 157). */
    @Bean
    PasswordEncoder passwordEncoder(IdentityProperties properties) {
        return new PasswordHashing(properties.passwords().hashesAtOnce());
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
     * in the X-XSRF-TOKEN header, and only there (ADR 159). SameSite=Strict; over HTTPS it is Secure and named
     * {@code __Host-XSRF-TOKEN}, so no sibling site can plant one (ADR 158); on the local HTTP stack, {@code XSRF-TOKEN}.
     */
    @Bean
    CookieCsrfTokenRepository csrfTokenRepository(IdentityProperties properties) {
        return csrfCookies(properties.session().cookie().secure());
    }

    /** The CSRF cookie, Secure and with the {@code __Host-} prefix or plain, as {@link #csrfTokenRepository} sets it. */
    public static CookieCsrfTokenRepository csrfCookies(boolean secure) {
        CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        repository.setCookieName(secure ? SessionCookie.HOST_PREFIX + CSRF_COOKIE : CSRF_COOKIE);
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
