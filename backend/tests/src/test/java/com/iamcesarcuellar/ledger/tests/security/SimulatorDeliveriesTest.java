package com.iamcesarcuellar.ledger.tests.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import com.iamcesarcuellar.ledger.simulator.SimulatorProperties;
import com.iamcesarcuellar.ledger.simulator.messages.Signatures;
import com.iamcesarcuellar.ledger.simulator.rail.Participant;
import com.iamcesarcuellar.ledger.simulator.rail.ParticipantClient;
import com.iamcesarcuellar.ledger.simulator.web.AdminController;
import com.sun.net.httpserver.HttpServer;
import io.micrometer.observation.ObservationRegistry;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The simulated rail calls only the ledgers of its own stack (ADR 170): an enrollment names a host the rail delivers to,
 * and no message goes to any other host, not even for a participant enrolled before that rule.
 */
@Tag("security")
class SimulatorDeliveriesTest {

    private static final byte[] MESSAGE = "<Document/>".getBytes(StandardCharsets.UTF_8);

    private static SimulatorProperties properties(String... hosts) {
        return new SimulatorProperties(null, null, null, null, null, List.of(hosts));
    }

    /** A key as a ledger sends one: 32 bytes in URL-safe Base64. */
    private static final String KEY = "c3ludGhldGljLWtleS1vZi10aGUtdGVzdHMtMzJieXQ";

    @Test
    void anEnrollmentNamesAHostTheRailDeliversTo() {
        AdminController admin = new AdminController(
                null, null, null, null, null, null, null, null, null, Clock.systemUTC(), properties("api"));
        for (String url : List.of(
                "http://postgres:5432/rail/v1",
                "http://worker:8080/actuator",
                "http://169.254.169.254/latest/meta-data",
                "http://127.0.0.1:8080/rail/v1",
                "http://api.example.test/rail/v1")) {
            assertThatThrownBy(
                            () -> admin.enroll(new AdminController.EnrollmentRequest("SYN-1", "Synthetic", url, KEY)))
                    .as(url)
                    .isInstanceOf(ApiProblem.class);
        }
        SimulatorProperties stack = properties("api");
        assertThat(stack.deliversTo("http://api:8080/rail/v1")).isTrue();
        assertThat(stack.deliversTo("https://API/rail/v1")).isTrue();
        assertThat(stack.deliversTo("ftp://api/rail/v1")).isFalse();
        assertThat(stack.deliversTo("http://user@api/rail/v1")).isFalse();
        assertThat(stack.deliversTo("not an address")).isFalse();
    }

    @Test
    void noMessageGoesToAHostTheRailDoesNotDeliverTo() throws IOException {
        AtomicInteger received = new AtomicInteger();
        HttpServer ledger = HttpServer.create(new InetSocketAddress(InetAddress.ofLiteral("127.0.0.1"), 0), 0);
        ledger.createContext("/", exchange -> {
            received.incrementAndGet();
            exchange.getRequestBody().readAllBytes();
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        });
        ledger.start();
        try {
            Participant enrolledBefore = new Participant(
                    "000123",
                    "ledger",
                    "Synthetic ledger",
                    "SYN-1",
                    "http://127.0.0.1:" + ledger.getAddress().getPort() + "/rail/v1",
                    Instant.now());
            assertThat(client(properties("api")).post(enrolledBefore, "/messages", MESSAGE))
                    .isNull();
            assertThat(received.get()).as("a host the rail does not deliver to").isZero();
            client(properties("127.0.0.1")).post(enrolledBefore, "/messages", MESSAGE);
            assertThat(received.get()).as("a host the rail delivers to").isEqualTo(1);
        } finally {
            ledger.stop(0);
        }
    }

    private static ParticipantClient client(SimulatorProperties properties) {
        return new ParticipantClient(
                properties,
                new Signatures(participant -> Signatures.keyBytes(KEY), properties, Clock.systemUTC()),
                ObservationRegistry.NOOP);
    }
}
