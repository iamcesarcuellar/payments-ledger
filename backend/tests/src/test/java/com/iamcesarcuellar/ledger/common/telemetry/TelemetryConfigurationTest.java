package com.iamcesarcuellar.ledger.common.telemetry;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.common.KeyValue;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.Tags;
import io.micrometer.core.instrument.config.MeterFilter;
import io.micrometer.core.instrument.distribution.DistributionStatisticConfig;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationFilter;
import io.micrometer.observation.ObservationPredicate;
import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import io.opentelemetry.api.common.Attributes;
import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.context.Context;
import io.opentelemetry.sdk.trace.samplers.SamplingDecision;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.http.server.observation.ServerRequestObservationContext;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * What the shared telemetry plumbing decides (ADR 207, 209, 210, 215): only the operations that move money, by POST, get
 * the buckets their objective of time is measured with; a request to one of them that ends before its controller keeps
 * its route; no span carries a whole address; a statement to the database is observed only inside a trace; and spans
 * are recorded only while something collects them.
 */
@Tag("unit")
class TelemetryConfigurationTest {

    private final TelemetryConfiguration configuration = new TelemetryConfiguration();

    @Test
    void onlyTheOperationsThatMoveMoneyGetTheBucketsOfTheirObjective() {
        MeterFilter filter = configuration.moneyOperationBuckets();
        double[] buckets = MoneyOperations.BUCKETS.stream()
                .mapToDouble(
                        seconds -> Duration.ofMillis(Math.round(seconds * 1000)).toNanos())
                .toArray();
        assertThat(MoneyOperations.BUCKETS).contains(0.5);
        for (String route : MoneyOperations.ROUTES) {
            assertThat(slos(filter, route, "POST")).as("POST " + route).containsExactly(buckets);
            assertThat(slos(filter, route, "GET"))
                    .as("GET " + route + ", a read")
                    .isEmpty();
        }
        assertThat(slos(filter, "/api/v1/wallets", "POST"))
                .as("POST /api/v1/wallets")
                .isEmpty();
        assertThat(slos(filter, "/api/v1/entries/{entryId}", "GET")).isEmpty();
    }

    @Test
    void aRequestToAnOperationThatMovesMoneyKeepsItsRouteWhenItEndsBeforeItsController() {
        ObservationFilter filter = configuration.moneyRouteBeforeItsController();
        String id = "0190a0b0-0000-7000-8000-000000000001";
        Observation.Context refused = filter.map(request("POST", "/api/v1/holds/" + id + "/capture", "UNKNOWN", 500));
        assertThat(route(refused))
                .as("refused at the door with a server error")
                .isEqualTo("/api/v1/holds/{holdId}/capture");
        assertThat(refused.getContextualName()).isEqualTo("POST /api/v1/holds/{holdId}/capture");
        for (String route : MoneyOperations.ROUTES) {
            String path = route.replaceAll("\\{[^}]+}", id);
            assertThat(route(filter.map(request("POST", path, "UNKNOWN", 500))))
                    .as("POST " + path)
                    .isEqualTo(route);
            assertThat(route(filter.map(request("GET", path, "UNKNOWN", 500))))
                    .as("GET " + path + ", a read")
                    .isEqualTo("UNKNOWN");
        }
        ServerRequestObservationContext unnamed = request("POST", "/api/v1/entries", "UNKNOWN", 503);
        unnamed.removeLowCardinalityKeyValue("http.route");
        assertThat(route(filter.map(unnamed))).as("with no route at all").isEqualTo("/api/v1/entries");
        assertThat(route(filter.map(request("POST", "/api/v1/wallets", "UNKNOWN", 500))))
                .as("POST /api/v1/wallets, which moves no money")
                .isEqualTo("UNKNOWN");
        assertThat(route(filter.map(request("POST", "/api/v1/entries", "NOT_FOUND", 404))))
                .as("not found, as on a service without the route")
                .isEqualTo("NOT_FOUND");
        assertThat(route(filter.map(request(
                        "POST", "/api/v1/entries/" + id + "/reverse", "/api/v1/entries/{entryId}/reverse", 201))))
                .as("a route its controller matched")
                .isEqualTo("/api/v1/entries/{entryId}/reverse");
    }

    @Test
    void noSpanCarriesAWholeAddress() {
        Observation.Context context = new Observation.Context();
        for (String attribute : TelemetryConfiguration.ADDRESSES) {
            context.addHighCardinalityKeyValue(
                    KeyValue.of(attribute, "/api/v1/wallets/0190a0b0-0000-7000-8000-000000000001"));
        }
        context.addHighCardinalityKeyValue(KeyValue.of("http.route", "/api/v1/wallets/{walletId}"));
        Observation.Context filtered = configuration.withoutAddresses().map(context);
        for (String attribute : TelemetryConfiguration.ADDRESSES) {
            assertThat(filtered.getHighCardinalityKeyValue(attribute))
                    .as(attribute)
                    .isNull();
        }
        assertThat(filtered.getHighCardinalityKeyValue("http.route")).isNotNull();
    }

    @Test
    void aStatementToTheDatabaseIsObservedOnlyInsideATrace() {
        Observation.Context context = new Observation.Context();
        ObservationPredicate outside = configuration.statementsInsideATrace(provider(tracer(null)));
        ObservationPredicate inside = configuration.statementsInsideATrace(provider(tracer(Span.NOOP)));
        assertThat(outside.test("jdbc.query", context))
                .as("a statement outside any trace")
                .isFalse();
        assertThat(inside.test("jdbc.query", context))
                .as("a statement inside a trace")
                .isTrue();
        assertThat(outside.test("http.server.requests", context))
                .as("a request")
                .isTrue();
        assertThat(outside.test("tasks.scheduled.execution", context))
                .as("a job's run")
                .isTrue();
    }

    @Test
    void spansAreRecordedOnlyWhileSomethingCollectsThem() {
        assertThat(decision(true)).isEqualTo(SamplingDecision.RECORD_AND_SAMPLE);
        assertThat(decision(false)).isEqualTo(SamplingDecision.DROP);
    }

    private SamplingDecision decision(boolean export) {
        return configuration
                .sampler(export)
                .shouldSample(
                        Context.root(),
                        "0af7651916cd43dd8448eb211c80319c",
                        "measure",
                        SpanKind.SERVER,
                        Attributes.empty(),
                        List.of())
                .getDecision();
    }

    /** A server's request as its observation stops: its method and path, the route it ended with, and its status. */
    private static ServerRequestObservationContext request(String method, String path, String route, int status) {
        MockHttpServletResponse answer = new MockHttpServletResponse();
        answer.setStatus(status);
        ServerRequestObservationContext context =
                new ServerRequestObservationContext(new MockHttpServletRequest(method, path), answer);
        context.addLowCardinalityKeyValue(KeyValue.of("http.route", route));
        context.setContextualName(method);
        return context;
    }

    private static String route(Observation.Context context) {
        KeyValue route = context.getLowCardinalityKeyValue("http.route");
        return route == null ? null : route.getValue();
    }

    private static double[] slos(MeterFilter filter, String route, String method) {
        Meter.Id id = new Meter.Id(
                MoneyOperations.SERVER_DURATION,
                Tags.of("http.route", route, "http.request.method", method),
                null,
                null,
                Meter.Type.TIMER);
        DistributionStatisticConfig config = filter.configure(id, DistributionStatisticConfig.DEFAULT);
        return config == null || config.getServiceLevelObjectiveBoundaries() == null
                ? new double[0]
                : config.getServiceLevelObjectiveBoundaries();
    }

    private static Tracer tracer(Span current) {
        return (Tracer) Proxy.newProxyInstance(
                Tracer.class.getClassLoader(), new Class<?>[] {Tracer.class}, new CurrentSpan(current));
    }

    /**
     * A tracer that answers only its current span, and what any object answers. Each tracer has a handler of its own, so
     * two tracers are equal when their handlers are the same one.
     */
    private static final class CurrentSpan implements InvocationHandler {

        private final Span current;

        CurrentSpan(Span current) {
            this.current = current;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] arguments) {
            return switch (method.getName()) {
                case "currentSpan" -> current;
                case "hashCode" -> hashCode();
                case "equals" ->
                    arguments[0] != null
                            && Proxy.isProxyClass(arguments[0].getClass())
                            && equals(Proxy.getInvocationHandler(arguments[0]));
                case "toString" -> "a tracer whose current span is " + current;
                default -> null;
            };
        }
    }

    private static ObjectProvider<Tracer> provider(Tracer tracer) {
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("tracer", tracer);
        return beans.getBeanProvider(Tracer.class);
    }
}
