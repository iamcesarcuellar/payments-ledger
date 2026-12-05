package com.iamcesarcuellar.ledger.tests.edgecases;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestDatabase;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import io.micrometer.core.instrument.composite.CompositeMeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * A refusal of the database is answered for the rule that refused it (ADR 206). A service that expects one of its keys to
 * refuse a write made at the same time as another (an address registered twice at once, a token's name, an account's
 * code, a holder's document, an entry reversed twice) answers its own problem only when that key refused. A refusal by
 * any other rule is an error of the server: a 500 that says nothing of the database, counted among the server's errors.
 * Each case has the database refuse one write of its own, as a unique key it does not expect would, and takes the rule
 * away afterwards. That each expected key still gets its own answer is tried where the races are (the concurrency
 * tests) and where the answers are (the other edge cases).
 */
@Tag("edge-cases")
class DatabaseRefusalAnswersTest {

    private static final String RULE = "refused_by_the_test";

    @Test
    void aRegistrationRefusedByAnotherRuleIsAnErrorOfTheServer() throws SQLException {
        String email = TestOrg.Person.newEmail();
        Api browser = Api.anonymous();
        browser.get("/api/v1/auth/csrf").expect(204);
        try (var _ = Refusal.on("identity.users", "NEW.email = '" + email + "'")) {
            unexpected(() -> browser.post(
                    "/api/v1/auth/register",
                    Map.of(
                            "email",
                            email,
                            "displayName",
                            "Synthetic person",
                            "password",
                            TestOrg.PASSWORD,
                            "organizationName",
                            "Synthetic organization " + UUID.randomUUID())));
        }
    }

    @Test
    void aTokenRefusedByAnotherRuleIsAnErrorOfTheServer() throws SQLException {
        TestOrg organization = TestOrg.create();
        try (var _ = Refusal.on("identity.api_tokens", "NEW.organization_id = '" + organization.id + "'")) {
            unexpected(() -> organization
                    .owner()
                    .post(
                            "/api/v1/organization/tokens",
                            Map.of("name", "Synthetic refused token", "scopes", List.of("entries.view"))));
        }
    }

    @Test
    void anAccountRefusedByAnotherRuleIsAnErrorOfTheServer() throws SQLException {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        Map<String, Object> account = Map.of(
                "parentId",
                group(api, "expenses"),
                "code",
                "5000.REFUSED",
                "name",
                "Synthetic refused costs",
                "kind",
                "posting",
                "currency",
                "COP");
        try (var _ = Refusal.on("accounts.accounts", "NEW.organization_id = '" + organization.id + "'")) {
            unexpected(() -> api.post("/api/v1/accounts", account, Keys.fresh()));
        }
    }

    @Test
    void aHolderRefusedByAnotherRuleIsAnErrorOfTheServerWhenCreatedAndWhenGivenADocument() throws SQLException {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet existing = organization.wallet("merchant");
        try (var _ = Refusal.on("accounts.holders", "NEW.organization_id = '" + organization.id + "'")) {
            unexpected(() -> api.post(
                    "/api/v1/wallets",
                    Map.of(
                            "holder",
                            Map.of(
                                    "kind",
                                    "customer",
                                    "externalReference",
                                    "SYN-" + UUID.randomUUID(),
                                    "name",
                                    "Synthetic refused holder"),
                            "currency",
                            "COP")));
            unexpected(() -> api.put(
                    "/api/v1/wallets/" + existing.id() + "/holder/document",
                    Map.of("type", "nit", "number", "999000222-3")));
        }
    }

    @Test
    void aReversalRefusedByAnotherRuleIsAnErrorOfTheServer() throws SQLException {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID entry = organization.entry(organization.account("payout_bank"), organization.account("capital"), 1_000);
        try (var _ = Refusal.on(
                "ledger.entries",
                "NEW.organization_id = '" + organization.id + "' AND NEW.reverses_entry_id IS NOT NULL")) {
            unexpected(() -> api.post(
                    "/api/v1/entries/" + entry + "/reverse",
                    Map.of("description", "Reversal of a synthetic entry"),
                    Keys.fresh()));
        }
        api.post(
                        "/api/v1/entries/" + entry + "/reverse",
                        Map.of("description", "Reversal of a synthetic entry"),
                        Keys.fresh())
                .expect(201);
    }

    /**
     * The write is answered as an error of the server, with nothing of the database in it, and the server's errors count
     * one more. The tests' application exports nothing, so its registry keeps no measure (ADR 210): while the write is
     * answered, a registry of the test's own is added to it, and keeps what the HTTP server measures. The tests run one
     * at a time, so what it keeps is this write's.
     */
    private static void unexpected(Supplier<Api.Reply> write) {
        CompositeMeterRegistry application = (CompositeMeterRegistry) TestApplication.bean(MeterRegistry.class);
        SimpleMeterRegistry meters = new SimpleMeterRegistry();
        application.add(meters);
        Api.Reply reply;
        try {
            reply = write.get();
        } finally {
            application.remove(meters);
        }
        assertThat(reply.status())
                .as("refused by a rule nobody expects → " + reply.text())
                .isEqualTo(500);
        assertThat(reply.problem()).isEqualTo("internal-error");
        assertThat(reply.text()).doesNotContain(RULE).doesNotContainIgnoringCase("duplicate");
        assertThat(serverErrors(meters)).as("the server's errors").isEqualTo(1);
    }

    /** The requests the API answered with 500, as its HTTP server's metric counts them. */
    private static long serverErrors(MeterRegistry meters) {
        long count = 0;
        for (Meter meter : meters.getMeters()) {
            String name = meter.getId().getName();
            String status = meter.getId().getTag("http.response.status_code");
            if (status == null) {
                status = meter.getId().getTag("status");
            }
            if (name.startsWith("http.server.request") && "500".equals(status) && meter instanceof Timer timer) {
                count += timer.count();
            }
        }
        return count;
    }

    private static UUID group(Api api, String purpose) {
        for (JsonNode account :
                api.get("/api/v1/accounts?limit=200").expect(200).at("/items")) {
            if (purpose.equals(account.path("purpose").asString(null))
                    && "group".equals(account.path("kind").asString(null))) {
                return UUID.fromString(account.get("id").asString());
            }
        }
        throw new AssertionError("The chart has no " + purpose + " group");
    }

    /**
     * While it is open, the database refuses each row written into the table for which the condition holds, as a unique
     * key would: with its SQL state and the name of a rule no service expects.
     */
    private record Refusal(String table, String function) implements AutoCloseable {

        static Refusal on(String table, String condition) throws SQLException {
            String function = table.substring(0, table.indexOf('.')) + "." + RULE;
            try (Connection admin = TestDatabase.connect();
                    Statement statement = admin.createStatement()) {
                statement.execute("CREATE FUNCTION " + function + "() RETURNS trigger LANGUAGE plpgsql AS $$ BEGIN"
                        + " IF " + condition + " THEN RAISE EXCEPTION 'refused by a rule of the test'"
                        + " USING ERRCODE = 'unique_violation', CONSTRAINT = '" + RULE + "'; END IF;"
                        + " RETURN NEW; END $$");
                statement.execute("CREATE TRIGGER " + RULE + " BEFORE INSERT OR UPDATE ON " + table
                        + " FOR EACH ROW EXECUTE FUNCTION " + function + "()");
            }
            return new Refusal(table, function);
        }

        @Override
        public void close() throws SQLException {
            try (Connection admin = TestDatabase.connect();
                    Statement statement = admin.createStatement()) {
                statement.execute("DROP TRIGGER " + RULE + " ON " + table);
                statement.execute("DROP FUNCTION " + function + "()");
            }
        }
    }
}
