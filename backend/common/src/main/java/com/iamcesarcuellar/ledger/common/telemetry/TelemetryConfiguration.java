package com.iamcesarcuellar.ledger.common.telemetry;

import io.micrometer.observation.ObservationPredicate;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.instrumentation.logback.appender.v1_0.OpenTelemetryAppender;
import java.time.Clock;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.observation.ServerRequestObservationContext;

/**
 * Telemetry plumbing shared by every service. Traces and metrics are configured by Spring Boot;
 * this class connects the logging system to the OpenTelemetry SDK so that log records travel with
 * the same trace context and reach the same collector.
 */
@Configuration(proxyBeanMethods = false)
public class TelemetryConfiguration {

    @Bean
    InitializingBean openTelemetryLogBridge(ObjectProvider<OpenTelemetry> openTelemetry) {
        return () -> openTelemetry.ifAvailable(OpenTelemetryAppender::install);
    }

    /** Health probes run every few seconds; tracing them would bury the traces that matter. */
    @Bean
    ObservationPredicate skipActuatorRequests() {
        return (name, context) -> !(context instanceof ServerRequestObservationContext request
                && request.getCarrier() != null
                && request.getCarrier().getRequestURI().startsWith("/actuator"));
    }

    /** Every timestamp the services produce is taken from this clock, in UTC. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
