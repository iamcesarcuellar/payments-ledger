package com.iamcesarcuellar.ledger.common.web;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.jackson.autoconfigure.JsonFactoryBuilderCustomizer;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.util.unit.DataSize;
import org.springframework.web.servlet.HandlerExceptionResolver;
import tools.jackson.core.StreamReadConstraints;

/**
 * The limits every service puts on what it reads (ADR 162): the size of a request body, before any other filter, and
 * the shape of a JSON document, whatever reads it: how deep it nests and how long a name, a number or a text may be. A
 * request body's size also bounds how many elements its JSON can hold, and each list a request takes has its own most.
 */
@Configuration(proxyBeanMethods = false)
public class HttpLimitsConfiguration {

    /** The deepest a JSON document nests: no request or answer of the services comes near it. */
    static final int MAX_DEPTH = 32;

    /** The longest name of a member of a JSON object. */
    static final int MAX_NAME_LENGTH = 256;

    /** The most digits of a JSON number: amounts are whole numbers of minor units, far shorter. */
    static final int MAX_NUMBER_LENGTH = 64;

    /** The longest text of a JSON document, which the files carried inside answers stay below. */
    static final int MAX_STRING_LENGTH = 16 * 1024 * 1024;

    @Bean
    FilterRegistrationBean<RequestBodyLimitFilter> requestBodyLimitFilter(
            @Value("${ledger.http.max-body-size:1MB}") DataSize maxBodySize,
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver) {
        FilterRegistrationBean<RequestBodyLimitFilter> registration =
                new FilterRegistrationBean<>(new RequestBodyLimitFilter(maxBodySize.toBytes(), resolver));
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        registration.setName("requestBodyLimitFilter");
        return registration;
    }

    @Bean
    JsonFactoryBuilderCustomizer jsonReadLimits() {
        return factory -> factory.streamReadConstraints(StreamReadConstraints.builder()
                .maxNestingDepth(MAX_DEPTH)
                .maxNameLength(MAX_NAME_LENGTH)
                .maxNumberLength(MAX_NUMBER_LENGTH)
                .maxStringLength(MAX_STRING_LENGTH)
                .build());
    }
}
