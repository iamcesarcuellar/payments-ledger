package com.iamcesarcuellar.ledger.common.telemetry;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.Appender;
import io.micrometer.common.KeyValue;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.config.MeterFilter;
import io.micrometer.core.instrument.distribution.DistributionStatisticConfig;
import io.micrometer.observation.ObservationFilter;
import io.micrometer.observation.ObservationPredicate;
import io.micrometer.tracing.Tracer;
import io.opentelemetry.api.OpenTelemetry;
import io.opentelemetry.instrumentation.logback.appender.v1_0.OpenTelemetryAppender;
import io.opentelemetry.sdk.trace.samplers.Sampler;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Clock;
import java.util.List;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.server.observation.ServerRequestObservationContext;

/**
 * Telemetry plumbing shared by every service. Traces and metrics are configured by Spring Boot; this class decides what
 * is spent on them when nothing collects them, keeps addresses out of the spans, gives the operations that move money
 * the buckets their objective is measured with and their route when they end before their controller, and connects the
 * logging system to the OpenTelemetry SDK so that log records travel with the same trace context and reach the same
 * collector.
 */
@Configuration(proxyBeanMethods = false)
public class TelemetryConfiguration {

    /** The span attributes that carry a whole address: its path names wallets, payments and people (ADR 215). */
    static final List<String> ADDRESSES = List.of("url.path", "url.full", "url.query", "http.url", "http.target");

    /** The route of a server's request under the OpenTelemetry conventions, and its value when no template matched. */
    static final String ROUTE = "http.route";

    static final String NO_ROUTE = "UNKNOWN";

    /**
     * With export on, every log record goes to the collector as well; with it off, the appender is taken off the root
     * logger, so that no record is ever converted for an exporter that does not exist (ADR 210).
     */
    @Bean
    InitializingBean openTelemetryLogBridge(
            ObjectProvider<OpenTelemetry> openTelemetry, @Value("${ledger.telemetry.export-enabled}") boolean export) {
        return () -> {
            if (export) {
                openTelemetry.ifAvailable(OpenTelemetryAppender::install);
                return;
            }
            if (LoggerFactory.getILoggerFactory() instanceof LoggerContext logging) {
                Logger root = logging.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
                Appender<ILoggingEvent> appender = root.getAppender("OPENTELEMETRY");
                if (appender != null) {
                    root.detachAppender(appender);
                    appender.stop();
                }
            }
        };
    }

    /**
     * Every span is recorded while something collects them, and the collector keeps what its tail sampling decides; with
     * export off none is recorded, whatever the caller's flag says. The trace context still crosses HTTP, the outbox and
     * Kafka, so the logs keep their trace identifiers either way (ADR 210).
     */
    @Bean
    Sampler sampler(@Value("${ledger.telemetry.export-enabled}") boolean export) {
        return export ? Sampler.parentBased(Sampler.alwaysOn()) : Sampler.alwaysOff();
    }

    /** Health probes run every few seconds; tracing them would bury the traces that matter. */
    @Bean
    ObservationPredicate skipActuatorRequests() {
        return (name, context) -> !(context instanceof ServerRequestObservationContext request
                && request.getCarrier() != null
                && request.getCarrier().getRequestURI().startsWith("/actuator"));
    }

    /**
     * A statement to the database is observed only inside a trace (ADR 210): the relay's polls and the measures of the
     * system's health run outside any operation, and each of their statements would open a trace of a single span, most
     * of what an idle service exports. The time of the statements (jdbc.query) is thereby the time of those of the
     * operations: requests, jobs and consumers.
     */
    @Bean
    ObservationPredicate statementsInsideATrace(ObjectProvider<Tracer> tracer) {
        return (name, context) -> {
            if (!name.startsWith("jdbc.")) {
                return true;
            }
            Tracer current = tracer.getIfAvailable();
            return current != null && current.currentSpan() != null;
        };
    }

    /** A span names its route, never its address: no identifier of a wallet, a payment or a person rides on it. */
    @Bean
    ObservationFilter withoutAddresses() {
        return context -> {
            for (String attribute : ADDRESSES) {
                context.removeHighCardinalityKeyValue(attribute);
            }
            return context;
        };
    }

    /**
     * A request to an operation that moves money keeps its route when it ends before its controller is chosen: refused
     * at the door, by an authentication that could not reach the database for instance, it ends with no template matched
     * (UNKNOWN). With its route, the objective of availability counts it, as the person who sent it saw it fail, and the
     * collector keeps its trace by the same rule as the others' (ADR 209, 210).
     */
    @Bean
    ObservationFilter moneyRouteBeforeItsController() {
        return context -> {
            if (context instanceof ServerRequestObservationContext request && request.getCarrier() != null) {
                KeyValue route = request.getLowCardinalityKeyValue(ROUTE);
                if (route == null || NO_ROUTE.equals(route.getValue())) {
                    HttpServletRequest sent = request.getCarrier();
                    String uri = sent.getRequestURI();
                    String path = uri == null
                            ? null
                            : uri.substring(sent.getContextPath().length());
                    MoneyOperations.routeOf(sent.getMethod(), path).ifPresent(money -> {
                        request.addLowCardinalityKeyValue(KeyValue.of(ROUTE, money));
                        request.setContextualName(sent.getMethod() + " " + money);
                    });
                }
            }
            return context;
        };
    }

    /**
     * The operations that move money are measured against their objective of time (ADR 209): their requests get the
     * buckets of {@link MoneyOperations#BUCKETS}; no other route does, which keeps the series few.
     */
    @Bean
    MeterFilter moneyOperationBuckets() {
        return new MeterFilter() {
            @Override
            public DistributionStatisticConfig configure(Meter.Id id, DistributionStatisticConfig config) {
                if (!MoneyOperations.SERVER_DURATION.equals(id.getName())
                        || !MoneyOperations.METHOD.equals(id.getTag("http.request.method"))
                        || !MoneyOperations.ROUTES.contains(id.getTag(ROUTE))) {
                    return config;
                }
                return DistributionStatisticConfig.builder()
                        .serviceLevelObjectives(MoneyOperations.bucketsInNanoseconds())
                        .build()
                        .merge(config);
            }
        };
    }

    /** Every timestamp the services produce is taken from this clock, in UTC. */
    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
