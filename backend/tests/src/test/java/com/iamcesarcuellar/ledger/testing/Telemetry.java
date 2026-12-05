package com.iamcesarcuellar.ledger.testing;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import tools.jackson.databind.JsonNode;

/**
 * What the stack's own observability container kept of the stack's telemetry (ADR 216), read as the tests need it: the
 * spans of a trace (Tempo), a query and the exemplars of a measurement (Prometheus), and the log lines of a trace (Loki).
 */
public final class Telemetry {

    /** A span of a trace: the service that sent it, its identifiers in hexadecimal, and its attributes as text. */
    public record Span(
            String service,
            String id,
            String parent,
            String name,
            String kind,
            long startNanos,
            boolean error,
            Map<String, String> attributes) {

        public String attribute(String key) {
            return attributes.getOrDefault(key, "");
        }

        @Override
        public String toString() {
            return service + " " + kind + " \"" + name + "\"" + (error ? " (error)" : "");
        }
    }

    private Telemetry() {}

    /** The spans Tempo has of a trace now; none while it has not received it. */
    public static List<Span> trace(String traceId) {
        Api.Reply reply = Stack.observability(3200, "/api/v2/traces/" + traceId);
        if (reply.status() == 404) {
            return List.of();
        }
        reply.expect(200);
        List<Span> spans = new ArrayList<>();
        for (JsonNode resource : Api.JSON.readTree(reply.bytes()).path("trace").path("resourceSpans")) {
            String service = "";
            for (JsonNode attribute : resource.path("resource").path("attributes")) {
                if ("service.name".equals(attribute.path("key").asString(""))) {
                    service = text(attribute.path("value"));
                }
            }
            for (JsonNode scope : resource.path("scopeSpans")) {
                for (JsonNode span : scope.path("spans")) {
                    Map<String, String> attributes = new TreeMap<>();
                    for (JsonNode attribute : span.path("attributes")) {
                        attributes.put(attribute.path("key").asString(""), text(attribute.path("value")));
                    }
                    spans.add(new Span(
                            service,
                            hex(span.path("spanId").asString("")),
                            hex(span.path("parentSpanId").asString("")),
                            span.path("name").asString(""),
                            span.path("kind").asString("").replace("SPAN_KIND_", ""),
                            Long.parseLong(span.path("startTimeUnixNano").asString("0")),
                            "STATUS_CODE_ERROR"
                                    .equals(span.path("status").path("code").asString("")),
                            attributes));
                }
            }
        }
        return spans;
    }

    /** The result of an instant query of Prometheus: its series, each with its labels and its value. */
    public static JsonNode query(String promql) {
        return Api.JSON
                .readTree(Stack.observability(9090, "/api/v1/query?query=" + encode(promql))
                        .expect(200)
                        .bytes())
                .path("data")
                .path("result");
    }

    /** Every series that matches a selector over all Prometheus kept, each as its labels, its name among them. */
    public static List<Map<String, String>> series(String selector) {
        List<Map<String, String>> all = new ArrayList<>();
        JsonNode data = Api.JSON
                .readTree(Stack.observability(9090, "/api/v1/series?match%5B%5D=" + encode(selector))
                        .expect(200)
                        .bytes())
                .path("data");
        for (JsonNode series : data) {
            Map<String, String> labels = new TreeMap<>();
            series.properties()
                    .forEach(
                            label -> labels.put(label.getKey(), label.getValue().asString("")));
            all.add(labels);
        }
        return all;
    }

    /** The exemplars Prometheus kept of a measurement between two instants: each series with its exemplars. */
    public static JsonNode exemplars(String promql, Instant from, Instant to) {
        return Api.JSON
                .readTree(Stack.observability(
                                9090,
                                "/api/v1/query_exemplars?query=" + encode(promql) + "&start=" + from.getEpochSecond()
                                        + "&end=" + (to.getEpochSecond() + 1))
                        .expect(200)
                        .bytes())
                .path("data");
    }

    /** The lines Loki kept of a service's logs, filtered by LogQL after the stream's selector, since an instant. */
    public static List<String> logs(String selectorAndFilters, Instant from) {
        JsonNode result = Api.JSON
                .readTree(Stack.observability(
                                3100,
                                "/loki/api/v1/query_range?query=" + encode(selectorAndFilters) + "&start="
                                        + from.getEpochSecond() + "000000000&limit=100")
                        .expect(200)
                        .bytes())
                .path("data")
                .path("result");
        List<String> lines = new ArrayList<>();
        for (JsonNode stream : result) {
            for (JsonNode value : stream.path("values")) {
                lines.add(value.path(1).asString(""));
            }
        }
        return lines;
    }

    /** The trace identifier of a W3C traceparent. */
    public static String traceId(String traceparent) {
        return traceparent.split("-", -1)[1];
    }

    private static String text(JsonNode value) {
        for (String kind : List.of("stringValue", "intValue", "boolValue", "doubleValue")) {
            if (value.has(kind)) {
                return value.path(kind).asString("");
            }
        }
        return value.toString();
    }

    private static String hex(String base64) {
        return base64.isEmpty()
                ? ""
                : HexFormat.of().formatHex(Base64.getDecoder().decode(base64));
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
