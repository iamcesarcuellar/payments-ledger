package com.iamcesarcuellar.ledger.tests.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.identity.AuthenticatedToken;
import com.iamcesarcuellar.ledger.identity.AuthenticatedUser;
import com.iamcesarcuellar.ledger.identity.IdentityProperties;
import com.iamcesarcuellar.ledger.identity.Role;
import com.iamcesarcuellar.ledger.identity.security.ProblemSecurityHandlers;
import com.iamcesarcuellar.ledger.identity.security.RequestLimitFilter;
import com.iamcesarcuellar.ledger.identity.security.RequestLimits;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestClock;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * The counts of requests per credential (ADR 161), tried on the filter alone with limits of its own: the tests' and the
 * stack's own limits per session and per token are set out of reach, so that the other tests never wait. A session and a
 * token each have their own count, wherever their requests come from, and spend nothing of their address's; a request
 * without a credential spends its address's. The counts are kept in memory, for at most a fixed number of credentials
 * and addresses: past that, new ones share one count.
 */
@Tag("security")
class RequestLimitsTest {

    private final TestClock clock = new TestClock();
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();

    /** Sessions hold 3 requests and regain 1 a second; tokens 4 and 2; addresses 2 and 1. */
    private RequestLimitFilter filter() {
        clock.freeze();
        IdentityProperties tests = TestApplication.bean(IdentityProperties.class);
        IdentityProperties limited = new IdentityProperties(
                tests.session(),
                tests.tokens(),
                tests.passwords(),
                tests.signIn(),
                tests.registration(),
                new IdentityProperties.RateLimits(3, 1, 4, 2, 2, 1));
        return new RequestLimitFilter(
                new RequestLimits(limited, clock), TestApplication.bean(ProblemSecurityHandlers.class), meters);
    }

    private static AuthenticatedUser session() {
        return new AuthenticatedUser(UUID.randomUUID(), "person@example.test", "Synthetic person", UUID.randomUUID());
    }

    private static AuthenticatedToken token() {
        return new AuthenticatedToken(
                UUID.randomUUID(), UUID.randomUUID(), "Synthetic token", UUID.randomUUID(), Role.ADMIN, Set.of());
    }

    /** One request through the filter from that address, by that caller or by nobody; answers its status. */
    private static MockHttpServletResponse request(RequestLimitFilter filter, Object caller, String address)
            throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/me");
        request.setRemoteAddr(address);
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        if (caller != null) {
            context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(caller, null, List.of()));
        }
        SecurityContextHolder.setContext(context);
        try {
            MockHttpServletResponse response = new MockHttpServletResponse();
            filter.doFilter(request, response, new MockFilterChain());
            return response;
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private static void passed(MockHttpServletResponse response) {
        assertThat(response.getStatus()).isEqualTo(200);
    }

    private static void limited(MockHttpServletResponse response, String retryAfter) throws Exception {
        assertThat(response.getStatus()).isEqualTo(429);
        assertThat(response.getHeader("Retry-After")).isEqualTo(retryAfter);
        assertThat(response.getContentAsString()).contains("too-many-requests");
    }

    @Test
    void aSessionHasItsOwnCountWhereverItsRequestsComeFrom() throws Exception {
        RequestLimitFilter filter = filter();
        AuthenticatedUser session = session();
        passed(request(filter, session, "198.51.100.1"));
        passed(request(filter, session, "198.51.100.2"));
        passed(request(filter, session, "198.51.100.3"));
        limited(request(filter, session, "198.51.100.4"), "1");
        passed(request(filter, session(), "198.51.100.4"));
        passed(request(filter, null, "198.51.100.4"));
        clock.advance(Duration.ofSeconds(1));
        passed(request(filter, session, "198.51.100.1"));
        limited(request(filter, session, "198.51.100.1"), "1");
        assertThat(meters.counter("ledger.identity.requests.limited", "kind", "session")
                        .count())
                .isEqualTo(2);
    }

    @Test
    void aTokenHasItsOwnCountAndRegainsItAtItsPace() throws Exception {
        RequestLimitFilter filter = filter();
        AuthenticatedToken token = token();
        for (int request = 1; request <= 4; request++) {
            passed(request(filter, token, "198.51.100.10"));
        }
        limited(request(filter, token, "198.51.100.10"), "1");
        passed(request(filter, token(), "198.51.100.10"));
        clock.advance(Duration.ofMillis(500));
        passed(request(filter, token, "198.51.100.10"));
        limited(request(filter, token, "198.51.100.10"), "1");
    }

    @Test
    void aRequestWithoutACredentialSpendsItsAddressesCount() throws Exception {
        RequestLimitFilter filter = filter();
        passed(request(filter, null, "198.51.100.20"));
        passed(request(filter, null, "198.51.100.20"));
        limited(request(filter, null, "198.51.100.20"), "1");
        passed(request(filter, null, "198.51.100.21"));
        passed(request(filter, session(), "198.51.100.20"));
    }

    /** Past the most kept, new addresses share one count, until the full ones are forgotten. */
    @Test
    void theCountsKeptInMemoryAreBounded() throws Exception {
        clock.freeze();
        IdentityProperties tests = TestApplication.bean(IdentityProperties.class);
        RequestLimits limits = new RequestLimits(
                new IdentityProperties(
                        tests.session(),
                        tests.tokens(),
                        tests.passwords(),
                        tests.signIn(),
                        tests.registration(),
                        new IdentityProperties.RateLimits(3, 1, 4, 2, 2, 1)),
                clock);
        for (int address = 0; address < RequestLimits.MAX_BUCKETS; address++) {
            assertThat(limits.take(RequestLimits.Kind.ORIGIN, "kept-" + address))
                    .isEmpty();
        }
        assertThat(limits.take(RequestLimits.Kind.ORIGIN, "new-1")).isEmpty();
        assertThat(limits.take(RequestLimits.Kind.ORIGIN, "new-2")).isEmpty();
        assertThat(limits.take(RequestLimits.Kind.ORIGIN, "new-3"))
                .as("the third new address, sharing the count of new ones")
                .isPresent();
        clock.advance(Duration.ofSeconds(2));
        assertThat(limits.take(RequestLimits.Kind.ORIGIN, "new-4")).isEmpty();
        assertThat(limits.take(RequestLimits.Kind.ORIGIN, "new-4")).isEmpty();
        assertThat(limits.take(RequestLimits.Kind.ORIGIN, "new-4"))
                .as("once the full counts are forgotten, a new address has a count of its own")
                .isPresent();
        assertThat(limits.take(RequestLimits.Kind.ORIGIN, "new-5")).isEmpty();
    }
}
