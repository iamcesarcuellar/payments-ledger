package com.iamcesarcuellar.ledger.api;

import com.iamcesarcuellar.ledger.identity.security.BearerRequests;
import com.iamcesarcuellar.ledger.identity.security.CredentialAuthenticationFilter;
import com.iamcesarcuellar.ledger.identity.security.CredentialResolver;
import com.iamcesarcuellar.ledger.identity.security.HeaderOnlyCsrfTokenRequestHandler;
import com.iamcesarcuellar.ledger.identity.security.ProblemSecurityHandlers;
import com.iamcesarcuellar.ledger.identity.security.RequestLimitFilter;
import com.iamcesarcuellar.ledger.identity.security.RequestLimits;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.DispatcherType;
import java.time.Duration;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.web.authentication.session.NullAuthenticatedSessionStrategy;
import org.springframework.security.web.csrf.CsrfTokenRepository;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.security.web.header.writers.StaticHeadersWriter;

/**
 * Request security of the API. No server-side HTTP session exists: each request is authenticated by its credential, an
 * API token in the Authorization header (Bearer scheme) or the panel session cookie (ADR 4, 101). Every write with the
 * session needs the CSRF token; a request with a token is authenticated by the token alone, never by a cookie, so it
 * needs none.
 */
@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
public class SecurityConfiguration {

    /** No feature of the browser is granted to anything the API answers. */
    static final String PERMISSIONS_POLICY =
            "accelerometer=(), camera=(), geolocation=(), gyroscope=(), magnetometer=(), microphone=(), payment=(), usb=()";

    /**
     * The endpoints where the simulated rail delivers its messages. They authenticate each message by the
     * participant's signature (ADR 42), checked by the endpoints themselves: no session, no CSRF token and no
     * credential resolver count here, so the panel's session cookie opens nothing under /rail.
     */
    @Bean
    @Order(1)
    SecurityFilterChain railSecurity(HttpSecurity http, ProblemSecurityHandlers problems) throws Exception {
        http.securityMatcher("/rail/**")
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                .exceptionHandling(
                        errors -> errors.authenticationEntryPoint(problems).accessDeniedHandler(problems))
                .authorizeHttpRequests(requests -> requests.dispatcherTypeMatchers(DispatcherType.ERROR)
                        .permitAll()
                        .requestMatchers(HttpMethod.POST, "/rail/v1/transfers", "/rail/v1/status-reports")
                        .permitAll()
                        .anyRequest()
                        .denyAll());
        return http.build();
    }

    @Bean
    SecurityFilterChain apiSecurity(
            HttpSecurity http,
            List<CredentialResolver> credentialResolvers,
            CsrfTokenRepository csrfTokenRepository,
            ProblemSecurityHandlers problems,
            RequestLimits limits,
            MeterRegistry meters,
            @Value("${ledger.http.strict-transport.max-age:365d}") Duration strictTransportMaxAge)
            throws Exception {
        CredentialAuthenticationFilter credentials =
                new CredentialAuthenticationFilter(credentialResolvers, problems, limits, meters);
        http
                // The CSRF token changes when a session begins or ends, where signing in and out set it (ADR 139). Each
                // request authenticates again, since no HTTP session exists, and Spring's own strategy took every
                // request for a new sign-in and replaced the token in every answer: a write of the session built while
                // another answer was on its way went out with a token its cookie no longer had. The token is read from
                // the X-XSRF-TOKEN header alone, never from a parameter (ADR 159).
                .csrf(csrf -> csrf.csrfTokenRepository(csrfTokenRepository)
                        .csrfTokenRequestHandler(new HeaderOnlyCsrfTokenRequestHandler())
                        .sessionAuthenticationStrategy(new NullAuthenticatedSessionStrategy())
                        .ignoringRequestMatchers(BearerRequests::matches))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .requestCache(AbstractHttpConfigurer::disable)
                // The API answers data, never a page (ADR 163): nothing may run, load or frame from its answers, and no
                // address leaves in a Referer. Strict transport is sent on answers that travelled over HTTPS.
                .headers(headers -> headers.contentSecurityPolicy(policy -> policy.policyDirectives(
                                "default-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'"))
                        .referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.NO_REFERRER))
                        .httpStrictTransportSecurity(strict -> strict.maxAgeInSeconds(strictTransportMaxAge.toSeconds())
                                .includeSubDomains(false))
                        .addHeaderWriter(new StaticHeadersWriter("Permissions-Policy", PERMISSIONS_POLICY))
                        .addHeaderWriter(new StaticHeadersWriter("Cross-Origin-Resource-Policy", "same-origin")))
                .exceptionHandling(
                        errors -> errors.authenticationEntryPoint(problems).accessDeniedHandler(problems))
                .addFilterBefore(credentials, AnonymousAuthenticationFilter.class)
                // Each request counts against its credential, or its origin without one (ADR 161), once it is known.
                .addFilterAfter(new RequestLimitFilter(limits, problems, meters), CredentialAuthenticationFilter.class)
                .authorizeHttpRequests(requests -> requests.dispatcherTypeMatchers(DispatcherType.ERROR)
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, "/actuator/health", "/actuator/health/**", "/actuator/info")
                        .permitAll()
                        .requestMatchers(
                                HttpMethod.GET,
                                "/api/v1/auth/csrf",
                                "/api/v1/auth/settings",
                                "/api/v1/openapi",
                                "/api/v1/openapi.yaml")
                        .permitAll()
                        .requestMatchers(
                                HttpMethod.POST, "/api/v1/auth/register", "/api/v1/auth/login", "/api/v1/auth/logout")
                        .permitAll()
                        .anyRequest()
                        .authenticated());
        return http.build();
    }
}
