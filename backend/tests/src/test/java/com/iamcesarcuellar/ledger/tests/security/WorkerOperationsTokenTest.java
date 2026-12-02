package com.iamcesarcuellar.ledger.tests.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.iamcesarcuellar.ledger.worker.OperationsTokenFilter;
import jakarta.servlet.ServletException;
import java.io.IOException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * The worker's operations ask for its operations token (ADR 178): without it, or with another, the request is answered
 * 401 authentication-required and never reaches the operation; its health asks for nothing. The stack's tests see the
 * same through the stack's worker, where the filter is registered.
 */
@Tag("security")
class WorkerOperationsTokenTest {

    private static final String TOKEN = "worker-operations-tests-only";

    private static MockHttpServletResponse call(String method, String path, String authorization)
            throws ServletException, IOException {
        MockHttpServletRequest request = new MockHttpServletRequest(method, path);
        if (authorization != null) {
            request.addHeader("Authorization", authorization);
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        new OperationsTokenFilter(TOKEN).doFilter(request, response, chain);
        if (chain.getRequest() != null) {
            response.setStatus(299);
        }
        return response;
    }

    @Test
    void anOperationWithoutTheTokenOrWithAnotherIsRefusedBeforeItRuns() throws Exception {
        for (String authorization : new String[] {
            null,
            "",
            "Bearer",
            "Bearer ",
            "Bearer worker-operations-tests-onl",
            "Bearer worker-operations-tests-only-and-more",
            "Basic d29ya2VyOm9wZXJhdGlvbnM=",
            TOKEN
        }) {
            MockHttpServletResponse response = call("POST", "/actuator/invariants/all", authorization);
            assertThat(response.getStatus()).as(String.valueOf(authorization)).isEqualTo(401);
            assertThat(response.getHeader("WWW-Authenticate")).startsWith("Bearer realm=");
            assertThat(response.getContentType()).isEqualTo("application/problem+json");
            assertThat(response.getContentAsString())
                    .contains("authentication-required")
                    .doesNotContain("worker-operations");
        }
    }

    @Test
    void theTokenOpensEveryOperation() throws Exception {
        for (String path : new String[] {
            "/actuator/events",
            "/actuator/events/rebuild/movements-projection/now",
            "/actuator/seals",
            "/actuator/invariants/all",
            "/actuator/info"
        }) {
            assertThat(call("POST", path, "Bearer " + TOKEN).getStatus())
                    .as(path)
                    .isEqualTo(299);
            assertThat(call("GET", path, "bearer " + TOKEN).getStatus())
                    .as(path)
                    .isEqualTo(299);
        }
    }

    @Test
    void theHealthAsksForNothing() throws Exception {
        assertThat(call("GET", "/actuator/health", null).getStatus()).isEqualTo(299);
        assertThat(call("GET", "/actuator/health/readiness", null).getStatus()).isEqualTo(299);
        assertThat(call("GET", "/actuator/healthy-looking", null).getStatus()).isEqualTo(401);
    }

    @Test
    void aWorkerWithoutATokenOrWithAShortOneDoesNotStart() {
        assertThatThrownBy(() -> new OperationsTokenFilter(null)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new OperationsTokenFilter("   ")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new OperationsTokenFilter("short-token"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining("short-token");
    }
}
