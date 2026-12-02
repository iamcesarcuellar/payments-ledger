package com.iamcesarcuellar.ledger.worker;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

/** Puts the operations token in front of every path of the worker's management endpoint (ADR 178). */
@Configuration(proxyBeanMethods = false)
public class OperationsConfiguration {

    @Bean
    FilterRegistrationBean<OperationsTokenFilter> operationsToken(
            @Value("${ledger.worker.operations-token}") String token) {
        FilterRegistrationBean<OperationsTokenFilter> registration =
                new FilterRegistrationBean<>(new OperationsTokenFilter(token));
        registration.addUrlPatterns("/actuator/*");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        return registration;
    }
}
