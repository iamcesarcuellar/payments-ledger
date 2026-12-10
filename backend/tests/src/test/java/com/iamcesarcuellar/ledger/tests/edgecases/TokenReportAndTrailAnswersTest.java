package com.iamcesarcuellar.ledger.tests.edgecases;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.iamcesarcuellar.ledger.common.ids.Actors;
import com.iamcesarcuellar.ledger.common.invariants.InvariantSettings;
import com.iamcesarcuellar.ledger.common.jobs.JobStatusMonitor;
import com.iamcesarcuellar.ledger.common.reports.ReportLimits;
import com.iamcesarcuellar.ledger.identity.IdentityProperties;
import com.iamcesarcuellar.ledger.identity.Role;
import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Footprint;
import com.iamcesarcuellar.ledger.testing.Invariants;
import com.iamcesarcuellar.ledger.testing.Jobs;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.Scenario;
import com.iamcesarcuellar.ledger.testing.SettlementDay;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestBank;
import com.iamcesarcuellar.ledger.testing.TestDatabase;
import com.iamcesarcuellar.ledger.testing.TestEvents;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import com.iamcesarcuellar.ledger.testing.TestRail;
import com.iamcesarcuellar.ledger.testing.WebhookReceiver;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import tools.jackson.databind.JsonNode;

/**
 * Answers of the API that no test had asked for yet, around API tokens, reports, seals, trails, the dashboard, the
 * system's health and the invariants, one test each: refusals with their problem types (and nothing written), what a
 * token may do once its creator's role changes and when its last use is written, what the CSV of a report carries
 * besides its rows, every finding of the seals' verification (the test database altered with its triggers off for one
 * session, and put back), the trail of each kind of operation and the explorer's filter by who recorded, the
 * dashboard's activity and attention items, the health of the outbox, of a job and of a projection being rebuilt, the
 * invariants' lease and two of their outcomes, and a flow in dollars beside one in pesos.
 */
@Tag("edge-cases")
class TokenReportAndTrailAnswersTest {

    /** The most operations one trail names (ADR 118). */
    private static final int TRAIL_ORIGINS = 20;

    /** The columns the ledger writes when it records an entry: what puts back an entry taken out by a test. */
    private static final String ENTRY_COLUMNS = "id, organization_id, kind, description, line_count, recorded_at, "
            + "recorded_by, origin_type, origin_id, reverses_entry_id";

    @AfterEach
    void letTheClockRunAgain() {
        TestApplication.CLOCK.resume();
    }

    @Test
    void aTokenNameIsTakenWhileALiveTokenHasItAndFreeOnceThatTokenIsRevoked() {
        TestOrg organization = TestOrg.create();
        Api owner = organization.owner();
        String name = "Synthetic integration " + UUID.randomUUID().toString().substring(0, 8);
        Api.Reply first = owner.post(
                        "/api/v1/organization/tokens", Map.of("name", name, "scopes", List.of("entries.view")))
                .expect(201);
        int tokens = tokenCount(owner);
        Api.Reply taken = owner.post(
                "/api/v1/organization/tokens", Map.of("name", "  " + name + " ", "scopes", List.of("payments.view")));
        assertThat(taken.status()).as(taken.text()).isEqualTo(409);
        assertThat(taken.problem()).isEqualTo("token-name-taken");
        assertThat(taken.string("/name")).isEqualTo(name);
        assertThat(tokenCount(owner)).as("no token was created").isEqualTo(tokens);
        owner.post("/api/v1/organization/tokens/" + first.id() + "/revoke", null)
                .expect(200);
        Api.Reply again = owner.post(
                        "/api/v1/organization/tokens", Map.of("name", name, "scopes", List.of("entries.view")))
                .expect(201);
        assertThat(again.id()).isNotEqualTo(first.id());
        assertThat(again.string("/status")).isEqualTo("active");
    }

    /** The bounds are exact to the millisecond: the clock stands still while they are tried. */
    @Test
    void aTokenExpiryOutsideItsRangeIsRefusedAndBothOfItsBoundsAreAccepted() {
        TestOrg organization = TestOrg.create();
        Api owner = organization.owner();
        Duration longest =
                TestApplication.bean(IdentityProperties.class).tokens().maxLifetime();
        int tokens = tokenCount(owner);
        try {
            Instant now = TestApplication.CLOCK.freeze();
            for (Instant wrong : List.of(
                    now.minusSeconds(1),
                    now.plusSeconds(60).minusMillis(1),
                    now.plus(longest).plusMillis(1))) {
                Api.Reply refused = createToken(owner, "Out of range", wrong);
                assertThat(refused.status()).as(wrong + " → " + refused.text()).isEqualTo(422);
                assertThat(refused.problem()).isEqualTo("token-expiry-out-of-range");
                assertThat(refused.number("/minimumSeconds")).isEqualTo(60);
                assertThat(refused.number("/maximumDays")).isEqualTo(longest.toDays());
            }
            assertThat(tokenCount(owner)).as("no token was created").isEqualTo(tokens);
            for (Instant bound : List.of(now.plusSeconds(60), now.plus(longest))) {
                Api.Reply accepted = createToken(owner, "At a bound", bound).expect(201);
                assertThat(Instant.parse(accepted.string("/expiresAt"))).isEqualTo(bound);
                assertThat(accepted.string("/status")).isEqualTo("active");
            }
        } finally {
            TestApplication.CLOCK.resume();
        }
        assertThat(tokenCount(owner)).isEqualTo(tokens + 2);
    }

    @Test
    void whatAPersonDoesForThemselvesIsRefusedToATokenWhateverItsScopes() {
        TestOrg organization = TestOrg.create();
        Api token = organization.api();
        List<Api.Reply> refused = List.of(
                token.get("/api/v1/me"),
                token.in(null).get("/api/v1/me"),
                token.get("/api/v1/organizations"),
                token.post("/api/v1/organizations", Map.of("name", "Synthetic organization of a token")));
        for (Api.Reply reply : refused) {
            assertThat(reply.status()).as(reply.text()).isEqualTo(403);
            assertThat(reply.problem()).isEqualTo("person-required");
        }
        assertThat(organization
                        .owner()
                        .get("/api/v1/organizations")
                        .expect(200)
                        .at("/items")
                        .size())
                .as("no organization was created")
                .isEqualTo(1);
        assertThat(organization.owner().get("/api/v1/me").expect(200).string("/user/id"))
                .isEqualTo(organization.ownerId.toString());
    }

    @Test
    void aTokenOfAnotherOrganizationOrOfNoneIsNotFoundAndIsNotRevoked() {
        TestOrg organization = TestOrg.create();
        TestOrg other = TestOrg.create();
        Api owner = organization.owner();
        Api.Reply foreign = other.owner()
                .post(
                        "/api/v1/organization/tokens",
                        Map.of("name", "Synthetic token of another organization", "scopes", List.of("entries.view")))
                .expect(201);
        for (UUID unknown : List.of(UUID.randomUUID(), foreign.id())) {
            Api.Reply read = owner.get("/api/v1/organization/tokens/" + unknown);
            Api.Reply revoke = owner.post("/api/v1/organization/tokens/" + unknown + "/revoke", null);
            for (Api.Reply reply : List.of(read, revoke)) {
                assertThat(reply.status()).as(reply.text()).isEqualTo(404);
                assertThat(reply.problem()).isEqualTo("token-not-found");
            }
        }
        assertThat(other.owner()
                        .get("/api/v1/organization/tokens/" + foreign.id())
                        .expect(200)
                        .string("/status"))
                .as("the other organization's token")
                .isEqualTo("active");
        Api.token(foreign.string("/secret"), other.id)
                .get("/api/v1/entries?limit=1")
                .expect(200);
    }

    @Test
    void aSealNumberTheOrganizationDoesNotHaveIsNotFound() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        assertThat(api.get("/api/v1/seals/status").expect(200).number("/lastNumber"))
                .isZero();
        assertSealNotFound(api, 1);
        organization.entry(organization.account("payout_bank"), organization.account("capital"), 9_000);
        assertThat(api.post("/api/v1/seals", null).expect(200).number("/created/0/number"))
                .isEqualTo(1);
        assertThat(api.get("/api/v1/seals/1").expect(200).at("/entryIds").size())
                .isEqualTo(1);
        for (long number : List.of(0L, 2L)) {
            assertSealNotFound(api, number);
        }
    }

    @Test
    void aStatementNamesOneAccountOrOneWalletNeverBothNorNeitherInEitherFormat() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        String from = "from=" + TestApplication.CLOCK.instant().minus(Duration.ofDays(1));
        String both = "accountId=" + wallet.accountId() + "&walletId=" + wallet.id() + "&" + from;
        for (String report : List.of("statement", "statement.csv")) {
            for (String query : List.of(from, both)) {
                Api.Reply refused = api.get("/api/v1/reports/" + report + "?" + query);
                assertThat(refused.status())
                        .as(report + "?" + query + " → " + refused.text())
                        .isEqualTo(400);
                assertThat(refused.problem()).isEqualTo("statement-account-required");
                assertThat(refused.headers().firstValue("Content-Type").orElse(""))
                        .as("no CSV began")
                        .doesNotContain("csv");
            }
        }
        api.get("/api/v1/reports/statement?walletId=" + wallet.id() + "&" + from)
                .expect(200);
        api.get("/api/v1/reports/statement.csv?accountId=" + wallet.accountId() + "&" + from)
                .expect(200);
    }

    @Test
    void aReportLongerThanTheLongestPeriodIsRefusedInEveryFormatAndTheLongestIsAnswered() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet merchant = organization.wallet("merchant");
        Duration longest = TestApplication.bean(ReportLimits.class).maxPeriod();
        Instant to = TestApplication.CLOCK.instant().truncatedTo(ChronoUnit.MILLIS);
        String tooLong = "&from=" + to.minus(longest).minus(Duration.ofDays(1)) + "&to=" + to;
        String longestPeriod = "&from=" + to.minus(longest) + "&to=" + to;
        List<String> reports = List.of(
                "/api/v1/reports/trial-balance?currency=COP",
                "/api/v1/reports/trial-balance.csv?currency=COP",
                "/api/v1/reports/statement?walletId=" + merchant.id(),
                "/api/v1/reports/statement.csv?walletId=" + merchant.id(),
                "/api/v1/reports/merchant-settlement?walletId=" + merchant.id(),
                "/api/v1/reports/merchant-settlement.csv?walletId=" + merchant.id());
        for (String report : reports) {
            Api.Reply refused = api.get(report + tooLong);
            assertThat(refused.status()).as(report + " → " + refused.text()).isEqualTo(422);
            assertThat(refused.problem()).as(report).isEqualTo("report-period-too-long");
            assertThat(refused.number("/maxDays")).as(report).isEqualTo(longest.toDays());
            api.get(report + longestPeriod).expect(200);
        }
    }

    /**
     * The statement's CSV counts its movements plus five rows, and past the limit it is refused before its first
     * byte, while its JSON, which is paged, still answers. The volume is put in the movements projection of a fresh
     * wallet by SQL (every movement keyed by a time-ordered identifier within the period) and taken out again.
     */
    @Test
    void aStatementCsvPastTheRowLimitIsRefusedBeforeItsFirstByteWhileItsJsonPagesOn() throws SQLException {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        int maxRows = TestApplication.bean(ReportLimits.class).maxRows();
        // Besides its movements the CSV carries its header, the opening, the totals, the closing and its last row.
        int movements = maxRows - 4;
        Instant at = TestApplication.CLOCK.instant().minus(Duration.ofDays(1)).truncatedTo(ChronoUnit.MILLIS);
        String period = "&from=" + at.minus(Duration.ofHours(1)) + "&to=" + at.plus(Duration.ofHours(1));
        String millis = String.format("%012x", at.toEpochMilli());
        String prefix = millis.substring(0, 8) + "-" + millis.substring(8);
        try (Tamper tamper = Tamper.open()) {
            // Entries and events numbered as the product numbers them: the instant's milliseconds, then version 7.
            assertThat(tamper.update("""
                    INSERT INTO ledger.movements (entry_id, line_no, organization_id, account_id, side, amount,
                        currency, entry_kind, origin_type, origin_id, reverses_entry_id, recorded_at, event_id)
                    SELECT CAST(CAST(? AS text) || '-7000-8000-' || lpad(to_hex(n), 12, '0') AS uuid), 1, ?, ?,
                        'credit', 1, 'COP', 'manual', NULL, NULL, NULL, ?,
                        CAST(CAST(? AS text) || '-7000-9000-' || lpad(to_hex(n), 12, '0') AS uuid)
                    FROM generate_series(1, ?) AS n""", prefix, organization.id, wallet.accountId(), at, prefix, movements))
                    .isEqualTo(movements);
            try {
                Api.Reply refused = api.get("/api/v1/reports/statement.csv?walletId=" + wallet.id() + period);
                assertThat(refused.status()).as(refused.text()).isEqualTo(422);
                assertThat(refused.problem()).isEqualTo("report-too-many-rows");
                assertThat(refused.number("/rows")).isEqualTo(movements + 5L);
                assertThat(refused.number("/maxRows")).isEqualTo(maxRows);
                assertThat(refused.text()).as("not a byte of the CSV").doesNotContain("account_id,account_code");
                Api.Reply page = api.get("/api/v1/reports/statement?walletId=" + wallet.id() + period + "&limit=5")
                        .expect(200);
                assertThat(page.number("/movements")).isEqualTo(movements);
                assertThat(page.at("/items").size()).isEqualTo(5);
                assertThat(page.string("/nextCursor")).isNotNull();
            } finally {
                assertThat(tamper.update(
                                "DELETE FROM ledger.movements WHERE organization_id = ? AND account_id = ?",
                                organization.id,
                                wallet.accountId()))
                        .isEqualTo(movements);
            }
        }
        Invariants.hold(organization.id);
    }

    @Test
    void aCreatorWhoseRoleIsLoweredNarrowsTheirTokenToWhatTheNewRoleGrants() {
        TestOrg organization = TestOrg.create();
        TestOrg.Person admin = organization.memberPerson(Role.ADMIN);
        Api.Reply created = admin.session()
                .in(organization.id)
                .post(
                        "/api/v1/organization/tokens",
                        Map.of(
                                "name",
                                "Synthetic token of an admin",
                                "scopes",
                                List.of("organization.view", "entries.view", "entries.record")))
                .expect(201);
        Api token = Api.token(created.string("/secret"), organization.id);
        UUID bank = organization.account("payout_bank");
        UUID capital = organization.account("capital");
        token.post("/api/v1/entries", TestOrg.entryBody("By the admin's token", bank, capital, 1_000), Keys.fresh())
                .expect(201);
        assertThat(permissions(token)).contains("entries.record");

        changeRole(organization, admin.userId(), Role.OPERATOR);
        Footprint before = Footprint.of(organization.id);
        Api.Reply refused = token.post(
                "/api/v1/entries", TestOrg.entryBody("After the role went down", bank, capital, 1_000), Keys.fresh());
        assertThat(refused.status()).as(refused.text()).isEqualTo(403);
        assertThat(refused.problem()).isEqualTo("permission-denied");
        assertThat(refused.string("/permission")).isEqualTo("entries.record");
        assertThat(Footprint.of(organization.id)).as("nothing written").isEqualTo(before);
        token.get("/api/v1/entries?limit=1").expect(200);
        assertThat(token.get("/api/v1/organization").expect(200).string("/role"))
                .isEqualTo("operator");
        assertThat(permissions(token))
                .contains("organization.view", "entries.view")
                .doesNotContain("entries.record");
        assertThat(codes(organization
                        .owner()
                        .get("/api/v1/organization/tokens/" + created.id())
                        .expect(200)
                        .at("/scopes")))
                .as("the token keeps its scopes")
                .contains("entries.record");

        changeRole(organization, admin.userId(), Role.ADMIN);
        token.post("/api/v1/entries", TestOrg.entryBody("After the role came back", bank, capital, 1_000), Keys.fresh())
                .expect(201);
        Invariants.hold(organization.id);
    }

    /** The clock stands still between the uses, so the interval is measured exactly. */
    @Test
    void aTokensLastUseIsWrittenAtMostOncePerInterval() {
        TestOrg organization = TestOrg.create();
        Api owner = organization.owner();
        Api.Reply created = owner.post(
                        "/api/v1/organization/tokens",
                        Map.of(
                                "name",
                                "Synthetic busy token "
                                        + UUID.randomUUID().toString().substring(0, 8),
                                "scopes",
                                List.of("entries.view")))
                .expect(201);
        Api token = Api.token(created.string("/secret"), organization.id);
        Duration interval =
                TestApplication.bean(IdentityProperties.class).tokens().touchInterval();
        assertThat(lastUse(owner, created.id())).as("never used").isNull();
        try {
            Instant first = TestApplication.CLOCK.freeze();
            token.get("/api/v1/entries?limit=1").expect(200);
            assertThat(lastUse(owner, created.id())).isEqualTo(first);
            TestApplication.CLOCK.advance(interval.minusSeconds(1));
            token.get("/api/v1/entries?limit=1").expect(200);
            assertThat(lastUse(owner, created.id()))
                    .as("used again within the interval")
                    .isEqualTo(first);
            TestApplication.CLOCK.advance(Duration.ofSeconds(2));
            token.get("/api/v1/entries?limit=1").expect(200);
            assertThat(lastUse(owner, created.id()))
                    .as("used again past the interval")
                    .isEqualTo(first.plus(interval).plusSeconds(1));
        } finally {
            TestApplication.CLOCK.resume();
        }
    }

    /**
     * What a CSV carries besides its rows: the trial balance's totals and equalities after its accounts, and the
     * settlement's summary and equalities before its operations; each says what the JSON says, and the whole stays
     * within the rows each counts against the limit (its accounts plus eight, its operations plus forty).
     */
    @Test
    void theTrialBalanceAndSettlementCsvCarryTheirTotalsAndChecksWithinTheRowsTheyCount() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        chargeAFee(api, 1000);
        TestOrg.Wallet merchant = organization.wallet("merchant");
        giveDocument(api, merchant, "nit", "999000222-3");
        Instant from =
                TestApplication.CLOCK.instant().truncatedTo(ChronoUnit.MILLIS).minusSeconds(1);
        String key = Scenario.mobileKey(api, merchant);
        UUID refunded = Scenario.pay(api, key, 300_000);
        Scenario.pay(api, key, 200_000);
        api.post(
                        "/api/v1/payments/" + refunded + "/refunds",
                        Map.of("amount", 50_000, "reason", "goods_returned"),
                        Keys.fresh())
                .expect(201);
        payout(api, merchant, destination(api, merchant), 120_000);

        JsonNode trial = api.get("/api/v1/reports/trial-balance?currency=COP&from=" + from)
                .expect(200)
                .json();
        List<List<String>> trialCsv = records(api.get("/api/v1/reports/trial-balance.csv?currency=COP&from=" + from)
                .expect(200)
                .bytes());
        int rows = trial.get("rows").size();
        List<List<String>> totals = ofRecord(trialCsv, "totals");
        List<List<String>> trialChecks = ofRecord(trialCsv, "check");
        assertThat(trialCsv.getFirst().getFirst()).isEqualTo("record");
        assertThat(ofRecord(trialCsv, "account")).hasSize(rows);
        assertThat(totals).hasSize(1);
        assertThat(Long.parseLong(totals.getFirst().get(9)))
                .isEqualTo(trial.get("totalDebits").asLong());
        assertThat(Long.parseLong(totals.getFirst().get(10)))
                .isEqualTo(trial.get("totalCredits").asLong());
        assertThat(trialChecks).hasSize(trial.get("checks").size());
        for (int index = 0; index < trialChecks.size(); index++) {
            assertThat(trialChecks.get(index).get(2))
                    .isEqualTo(trial.at("/checks/" + index + "/name").asString());
            assertThat(trialChecks.get(index).get(13))
                    .as(trialChecks.get(index).get(2))
                    .isEqualTo("true");
        }
        assertThat(trialCsv).hasSize(1 + rows + 1 + trialChecks.size());
        assertThat(trialCsv.size())
                .as("within the rows the trial balance counts")
                .isLessThanOrEqualTo(rows + 8);

        String settlementQuery = "?walletId=" + merchant.id() + "&from=" + from;
        JsonNode settlement = api.get("/api/v1/reports/merchant-settlement" + settlementQuery)
                .expect(200)
                .json();
        List<List<String>> settlementCsv = records(api.get("/api/v1/reports/merchant-settlement.csv" + settlementQuery)
                .expect(200)
                .bytes());
        Map<String, List<String>> summaries = new LinkedHashMap<>();
        ofRecord(settlementCsv, "summary").forEach(record -> summaries.put(record.get(1), record));
        assertThat(amount(summaries, "opening_balance"))
                .isEqualTo(settlement.get("openingBalance").asLong());
        assertThat(amount(summaries, "payments_gross"))
                .isEqualTo(settlement.at("/payments/gross").asLong());
        assertThat(summaries.get("payments_gross").get(2)).isEqualTo("2");
        assertThat(amount(summaries, "payments_net"))
                .isEqualTo(settlement.at("/payments/net").asLong());
        assertThat(amount(summaries, "refunds")).isEqualTo(50_000);
        assertThat(amount(summaries, "payouts_requested")).isEqualTo(120_000);
        assertThat(amount(summaries, "computed_closing"))
                .isEqualTo(settlement.get("computedClosing").asLong());
        assertThat(amount(summaries, "closing_balance"))
                .isEqualTo(settlement.get("closingBalance").asLong());
        assertThat(amount(summaries, "ledger_balance"))
                .isEqualTo(settlement.get("ledgerBalance").asLong());
        List<List<String>> settlementChecks = ofRecord(settlementCsv, "check");
        assertThat(settlementChecks).hasSize(settlement.get("checks").size());
        settlementChecks.forEach(
                check -> assertThat(check.get(6)).as(check.get(1)).isEqualTo("true"));
        List<List<String>> operations = ofRecord(settlementCsv, "operation");
        JsonNode listed = settlement.get("operations");
        assertThat(operations).hasSize(listed.size());
        for (int index = 0; index < operations.size(); index++) {
            JsonNode operationId = listed.get(index).get("operationId");
            assertThat(operations.get(index).get(8)).isEqualTo(absent(operationId) ? "" : operationId.asString());
        }
        assertThat(settlementCsv).hasSize(1 + summaries.size() + settlementChecks.size() + operations.size());
        assertThat(settlementCsv.size())
                .as("within the rows the settlement counts")
                .isLessThanOrEqualTo(listed.size() + 40);
        assertThat(settlement.get("balanced").asBoolean()).isTrue();
        Invariants.hold(organization.id);
    }

    /**
     * One entry more than a seal takes, recorded more than the margin before sealing: the call makes two seals, and
     * the newest entry, left for the second, was recorded before the first was made. That is a warning, not a
     * mismatch.
     */
    @Test
    void anEntrySealedAfterTheSealBeforeItsOwnByMoreThanTheMarginIsAWarningNotAMismatch() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        int maxEntries = setting("ledger.seals.max-entries", Integer.class, 1000);
        Duration margin = setting("ledger.seals.late-entry-margin", Duration.class, Duration.ofMinutes(1));
        UUID bank = organization.account("payout_bank");
        UUID capital = organization.account("capital");
        List<UUID> entries = new ArrayList<>();
        for (int index = 0; index <= maxEntries; index++) {
            entries.add(organization.entry(bank, capital, 1_000L + index));
        }
        TestApplication.CLOCK.advance(margin.plusMinutes(1));
        JsonNode sealed = api.post("/api/v1/seals", null).expect(200).json();
        assertThat(sealed.get("created").size()).isEqualTo(2);
        assertThat(sealed.at("/created/0/entryCount").asInt()).isEqualTo(maxEntries);
        assertThat(sealed.at("/created/1/entryCount").asInt()).isEqualTo(1);
        Instant firstSealedAt = instant(sealed.at("/created/0/sealedAt"));
        UUID late = UUID.fromString(api.get("/api/v1/seals/2").expect(200).string("/entryIds/0"));
        assertThat(entries).contains(late);
        JsonNode verification = verify(api);
        assertThat(verification.get("intact").asBoolean())
                .as("a warning does not break the chain")
                .isTrue();
        assertThat(verification.get("mismatches").size()).isZero();
        assertThat(verification.get("warnings").size()).isEqualTo(1);
        JsonNode warning = verification.at("/warnings/0");
        assertThat(warning.get("problem").asString()).isEqualTo("late_entry");
        assertThat(warning.get("sealNumber").asLong()).isEqualTo(2);
        assertThat(warning.get("entryId").asString()).isEqualTo(late.toString());
        assertThat(instant(warning.get("previousSealedAt"))).isEqualTo(firstSealedAt);
        assertThat(instant(warning.get("recordedAt"))).isBefore(firstSealedAt.minus(margin));
    }

    @Test
    void aSealWhoseOwnFieldsChangedIsSealAltered() throws SQLException {
        SealedLedger sealed = sealedInTwo();
        UUID organizationId = sealed.organization().id;
        try (Tamper tamper = Tamper.open()) {
            assertThat(tamper.update(
                            "UPDATE ledger.seals SET sealed_at = sealed_at + interval '1 millisecond' "
                                    + "WHERE organization_id = ? AND number = 1",
                            organizationId))
                    .isEqualTo(1);
            try {
                JsonNode verification = verify(sealed.api());
                assertThat(verification.get("intact").asBoolean()).isFalse();
                assertThat(findings(verification)).containsExactly("1 seal_altered");
                assertThat(verification.at("/firstMismatch/problem").asString()).isEqualTo("seal_altered");
            } finally {
                assertThat(tamper.update(
                                "UPDATE ledger.seals SET sealed_at = sealed_at - interval '1 millisecond' "
                                        + "WHERE organization_id = ? AND number = 1",
                                organizationId))
                        .isEqualTo(1);
            }
        }
        assertIntactAgain(sealed);
    }

    /**
     * A rule that fails is said as failing wherever it is read, and kept in its history once it holds again: the
     * invariants answer it with its failure, the dashboard counts it among what asks for attention, and the health is
     * bad while it fails. A seal altered under the ledger, then put back, makes it fail.
     */
    @Test
    void aFailingRuleIsSaidWhereverItIsReadAndKeptInItsHistoryOnceItHoldsAgain() throws SQLException {
        SealedLedger sealed = sealedInTwo();
        Api api = sealed.api();
        UUID organizationId = sealed.organization().id;
        try (Tamper tamper = Tamper.open()) {
            assertThat(tamper.update(
                            "UPDATE ledger.seals SET sealed_at = sealed_at + interval '1 millisecond' "
                                    + "WHERE organization_id = ? AND number = 1",
                            organizationId))
                    .isEqualTo(1);
            try {
                JsonNode evaluated = api.post("/api/v1/invariants/evaluations", null)
                        .expect(200)
                        .json();
                assertThat(rule(evaluated, "seal-chain-verifies").get("status").asString())
                        .isEqualTo("fails");
                assertThat(evaluated.get("failing").asLong()).isEqualTo(1);
                assertThat(evaluated.get("failures").size()).isEqualTo(1);
                JsonNode failure = evaluated.at("/failures/0");
                assertThat(failure.get("invariant").asString()).isEqualTo("seal-chain-verifies");
                assertThat(failure.get("evaluations").asInt()).isEqualTo(1);
                assertThat(absent(failure.path("recoveredAt")))
                        .as("failing still")
                        .isTrue();
                assertThat(count(attention(api), "invariants_failing")).isEqualTo(1);
                JsonNode health = health(api);
                assertThat(health.at("/invariants/state").asString()).isEqualTo("bad");
                assertThat(health.at("/invariants/failing").asLong()).isEqualTo(1);
                assertThat(health.get("state").asString()).isEqualTo("bad");
            } finally {
                assertThat(tamper.update(
                                "UPDATE ledger.seals SET sealed_at = sealed_at - interval '1 millisecond' "
                                        + "WHERE organization_id = ? AND number = 1",
                                organizationId))
                        .isEqualTo(1);
            }
        }
        JsonNode evaluated =
                api.post("/api/v1/invariants/evaluations", null).expect(200).json();
        assertThat(evaluated.get("failing").asLong()).isZero();
        assertThat(evaluated.at("/failures/0/invariant").asString()).isEqualTo("seal-chain-verifies");
        assertThat(absent(evaluated.at("/failures/0/recoveredAt")))
                .as("kept in the history, as recovered")
                .isFalse();
        assertThat(count(attention(api), "invariants_failing")).isZero();
        JsonNode health = health(api);
        assertThat(health.at("/invariants/failing").asLong()).isZero();
        assertThat(health.at("/invariants/state").asString())
                .as("no longer bad: what a rule cannot evaluate here asks for attention only")
                .isNotEqualTo("bad");
        assertIntactAgain(sealed);
    }

    @Test
    void aSealThatNoLongerNamesTheFingerprintOfTheOneBeforeBreaksTheChain() throws SQLException {
        SealedLedger sealed = sealedInTwo();
        UUID organizationId = sealed.organization().id;
        byte[] previous = TestApplication.jdbc()
                .sql("SELECT previous_sha256 FROM ledger.seals WHERE organization_id = :org AND number = 2")
                .param("org", organizationId)
                .query(byte[].class)
                .single();
        try (Tamper tamper = Tamper.open()) {
            assertThat(tamper.update(
                            "UPDATE ledger.seals SET previous_sha256 = sha256(previous_sha256) "
                                    + "WHERE organization_id = ? AND number = 2",
                            organizationId))
                    .isEqualTo(1);
            try {
                JsonNode verification = verify(sealed.api());
                assertThat(verification.get("intact").asBoolean()).isFalse();
                // The fingerprint of the seal before is one of the seal's own fields too.
                assertThat(findings(verification)).containsExactlyInAnyOrder("2 chain_broken", "2 seal_altered");
                assertThat(verification.at("/firstMismatch/problem").asString()).isEqualTo("chain_broken");
            } finally {
                assertThat(tamper.update(
                                "UPDATE ledger.seals SET previous_sha256 = ? WHERE organization_id = ? "
                                        + "AND number = 2",
                                previous,
                                organizationId))
                        .isEqualTo(1);
            }
        }
        assertIntactAgain(sealed);
    }

    @Test
    void aSealedEntryGoneFromTheLedgerIsEntryMissingAndItsSealsTotalsChanged() throws SQLException {
        SealedLedger sealed = sealedInTwo();
        UUID gone = sealed.first().get(1);
        try (Tamper tamper = Tamper.open()) {
            tamper.execute("CREATE TEMP TABLE kept_entry AS SELECT * FROM ledger.entries WHERE id = '" + gone + "'");
            assertThat(tamper.update("DELETE FROM ledger.entries WHERE id = ?", gone))
                    .isEqualTo(1);
            try {
                JsonNode verification = verify(sealed.api());
                assertThat(verification.get("intact").asBoolean()).isFalse();
                assertThat(findings(verification))
                        .containsExactlyInAnyOrder("1 entry_missing " + gone, "1 totals_changed");
            } finally {
                assertThat(tamper.update("INSERT INTO ledger.entries (" + ENTRY_COLUMNS + ") SELECT " + ENTRY_COLUMNS
                                + " FROM kept_entry"))
                        .isEqualTo(1);
            }
        }
        assertIntactAgain(sealed);
    }

    @Test
    void anEntryTheDatabasePlacesInAnotherSealIsExtraThereAndUnplacedInItsOwn() throws SQLException {
        SealedLedger sealed = sealedInTwo();
        UUID moved = sealed.second().getFirst();
        try (Tamper tamper = Tamper.open()) {
            assertThat(tamper.update("UPDATE ledger.sealed_entries SET seal_number = 1 WHERE entry_id = ?", moved))
                    .isEqualTo(1);
            try {
                JsonNode verification = verify(sealed.api());
                assertThat(verification.get("intact").asBoolean()).isFalse();
                assertThat(findings(verification))
                        .containsExactlyInAnyOrder("1 entry_extra " + moved, "2 entry_unplaced " + moved);
            } finally {
                assertThat(tamper.update("UPDATE ledger.sealed_entries SET seal_number = 2 WHERE entry_id = ?", moved))
                        .isEqualTo(1);
            }
        }
        assertIntactAgain(sealed);
    }

    @Test
    void aChainHeadThatNamesAnotherSealThanTheLastIsHeadMismatch() throws SQLException {
        SealedLedger sealed = sealedInTwo();
        UUID organizationId = sealed.organization().id;
        try (Tamper tamper = Tamper.open()) {
            assertThat(tamper.update(
                            "UPDATE ledger.seal_chains SET last_number = last_number - 1 "
                                    + "WHERE organization_id = ?",
                            organizationId))
                    .isEqualTo(1);
            try {
                JsonNode verification = verify(sealed.api());
                assertThat(verification.get("intact").asBoolean()).isFalse();
                assertThat(findings(verification)).containsExactly("2 head_mismatch");
            } finally {
                assertThat(tamper.update(
                                "UPDATE ledger.seal_chains SET last_number = last_number + 1 "
                                        + "WHERE organization_id = ?",
                                organizationId))
                        .isEqualTo(1);
            }
        }
        assertIntactAgain(sealed);
    }

    /**
     * A token of the owner proposes an adjustment: the owner neither approves nor rejects it (the dual approval is by
     * two people), and the dashboard tells each reader how many waiting adjustments they may approve; another person
     * does.
     */
    @Test
    void aTokensProposalIsNeverDecidedByItsCreatorAndTheDashboardTellsWhoMayApproveIt() {
        Reconciled reconciled = reconciledWithTwoDifferences(8_888);
        TestOrg organization = reconciled.organization();
        Api token = reconciled.api();
        Api owner = organization.owner();
        Api admin = organization.member(Role.ADMIN);
        Api.Reply proposed = token.post(
                        "/api/v1/reconciliation/differences/" + reconciled.phantom() + "/adjustments",
                        Map.of("note", "Proposed by a synthetic back office"),
                        Keys.fresh())
                .expect(201);
        UUID adjustment = proposed.id();
        assertThat(proposed.string("/proposedByKind")).isEqualTo("token");
        assertThat(proposed.string("/status")).isEqualTo("pending");
        JsonNode forOwner = item(attention(owner), "adjustments_pending");
        assertThat(forOwner.get("count").asLong()).isEqualTo(1);
        assertThat(forOwner.get("canApprove").asLong())
                .as("never what one's own token proposed")
                .isZero();
        JsonNode forAdmin = item(attention(admin), "adjustments_pending");
        assertThat(forAdmin.get("count").asLong()).isEqualTo(1);
        assertThat(forAdmin.get("canApprove").asLong()).isEqualTo(1);

        Footprint before = Footprint.of(organization.id);
        String path = "/api/v1/reconciliation/adjustments/" + adjustment;
        for (Api.Reply refused : List.of(
                owner.post(path + "/approve", Map.of("note", "Approved by the token's creator"), Keys.fresh()),
                owner.post(path + "/reject", Map.of("note", "Rejected by the token's creator"), Keys.fresh()))) {
            assertThat(refused.status()).as(refused.text()).isEqualTo(403);
            assertThat(refused.problem()).isEqualTo("own-proposal");
            assertThat(refused.string("/adjustmentId")).isEqualTo(adjustment.toString());
        }
        assertThat(Footprint.of(organization.id)).as("nothing written").isEqualTo(before);
        assertThat(token.get(path).expect(200).string("/status")).isEqualTo("pending");

        Api.Reply approved = admin.post(path + "/approve", Map.of("note", "Approved by another person"), Keys.fresh())
                .expect(200);
        assertThat(approved.string("/status")).isEqualTo("approved");
        assertThat(approved.string("/decidedByKind")).isEqualTo("person");
        assertThat(approved.string("/entryId")).isNotNull();
        assertThat(count(attention(admin), "adjustments_pending")).isZero();
        assertThat(count(attention(admin), "differences_open")).isEqualTo(1);
        assertThat(token.get("/api/v1/reconciliation/differences/" + reconciled.omitted())
                        .expect(200)
                        .string("/difference/status"))
                .isEqualTo("open");
        Invariants.hold(organization.id);
    }

    /**
     * A person's own proposal is not among what the dashboard says they may approve, as a token's is not among its
     * creator's; another person with the right may approve it, and is told so.
     */
    @Test
    void aPersonsOwnProposalIsNotAmongWhatTheDashboardSaysTheyMayApprove() {
        Reconciled reconciled = reconciledWithTwoDifferences(6_666);
        TestOrg organization = reconciled.organization();
        Api owner = organization.owner();
        Api admin = organization.member(Role.ADMIN);
        Api.Reply proposed = admin.post(
                        "/api/v1/reconciliation/differences/" + reconciled.phantom() + "/adjustments",
                        Map.of("note", "Proposed by a synthetic admin"),
                        Keys.fresh())
                .expect(201);
        assertThat(proposed.string("/proposedByKind")).isEqualTo("person");
        JsonNode forProposer = item(attention(admin), "adjustments_pending");
        assertThat(forProposer.get("count").asLong()).isEqualTo(1);
        assertThat(forProposer.get("canApprove").asLong())
                .as("never one's own proposal")
                .isZero();
        JsonNode forOwner = item(attention(owner), "adjustments_pending");
        assertThat(forOwner.get("count").asLong()).isEqualTo(1);
        assertThat(forOwner.get("canApprove").asLong()).isEqualTo(1);
        Api.Reply refused = admin.post(
                "/api/v1/reconciliation/adjustments/" + proposed.id() + "/approve",
                Map.of("note", "Approved by its own proposer"),
                Keys.fresh());
        assertThat(refused.status()).as(refused.text()).isEqualTo(403);
        assertThat(refused.problem()).isEqualTo("own-proposal");
    }

    @Test
    void theTrailOfAHoldIsTheCaptureThatComesFromIt() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet customer = organization.wallet("customer");
        TestOrg.Wallet merchant = organization.wallet("merchant");
        UUID funding = organization.fund(customer, 200_000);
        UUID hold = api.post(
                        "/api/v1/holds",
                        Map.of(
                                "accountId",
                                customer.accountId(),
                                "amount",
                                50_000,
                                "currency",
                                "COP",
                                "description",
                                "Synthetic hold for its trail",
                                "expiresIn",
                                3600),
                        Keys.fresh())
                .expect(201)
                .id();
        api.post(
                        "/api/v1/holds/" + hold + "/capture",
                        Map.of(
                                "amount",
                                30_000,
                                "destinations",
                                List.of(Map.of("accountId", merchant.accountId(), "amount", 30_000))),
                        Keys.fresh())
                .expect(200);
        JsonNode trail = trail(api, "hold:" + hold);
        assertThat(kinds(trail)).containsExactly("hold_capture");
        assertThat(trail.at("/entries/0/origin/type").asString()).isEqualTo("hold");
        assertThat(trail.at("/entries/0/origin/id").asString()).isEqualTo(hold.toString());
        assertThat(entryIds(trail)).doesNotContain(funding);
        assertEffect(trail, customer.accountId(), -30_000, "decrease");
        assertEffect(trail, merchant.accountId(), 30_000, "increase");
        assertBalanced(trail, 30_000);
        Invariants.hold(organization.id);
    }

    @Test
    void theTrailOfAPayoutIsItsStepsWhetherTheBankPaidOrRejectedIt() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        giveDocument(api, wallet, "cc", "9990000123");
        organization.fund(wallet, 2_000_000);
        Scenario.mobileKey(api, wallet);
        UUID destination = destination(api, wallet);
        UUID paid = payout(api, wallet, destination, 150_000);
        UUID rejected = payout(api, wallet, destination, 160_000);
        api.post("/api/v1/payouts/batches", null).expect(201);
        Jobs.exchangeWithTheBank();
        String participant = TestApplication.bean(TestRail.class).participantOf(organization.id);
        TestApplication.bean(TestBank.class).close(participant, Map.of(rejected, "AC01"));
        Jobs.exchangeWithTheBank();
        assertThat(api.get("/api/v1/payouts/" + paid).expect(200).string("/status"))
                .isEqualTo("paid");
        assertThat(api.get("/api/v1/payouts/" + rejected).expect(200).string("/status"))
                .isEqualTo("rejected");
        UUID inTransit = organization.account("payouts_in_transit");
        UUID bank = organization.account("payout_bank");

        JsonNode paidTrail = trail(api, "payout:" + paid);
        assertThat(kinds(paidTrail)).containsExactly("payout_request", "payout_settlement");
        assertEffect(paidTrail, wallet.accountId(), -150_000, "decrease");
        assertEffect(paidTrail, inTransit, 0, "none");
        assertEffect(paidTrail, bank, -150_000, "decrease");
        assertBalanced(paidTrail, 300_000);

        JsonNode rejectedTrail = trail(api, "payout:" + rejected);
        assertThat(kinds(rejectedTrail)).containsExactly("payout_request", "payout_rejection");
        assertEffect(rejectedTrail, wallet.accountId(), 0, "none");
        assertEffect(rejectedTrail, inTransit, 0, "none");
        assertBalanced(rejectedTrail, 320_000);

        JsonNode both = trail(api, "payout:" + paid, "payout:" + rejected);
        assertThat(entryIds(both)).hasSize(4).containsAll(entryIds(paidTrail)).containsAll(entryIds(rejectedTrail));
        for (int index = 1; index < 4; index++) {
            Instant previous = instant(both.at("/entries/" + (index - 1) + "/recordedAt"));
            assertThat(instant(both.at("/entries/" + index + "/recordedAt")))
                    .as("in the order they were recorded")
                    .isAfterOrEqualTo(previous);
        }
        assertEffect(both, wallet.accountId(), -150_000, "decrease");
        assertBalanced(both, 620_000);
        Invariants.hold(organization.id);
    }

    /**
     * The trail of a return without its payment: the entry that gives back what the payment was charged comes from
     * the return, and the capture of the hold that kept the net apart comes from that hold; together they give the
     * payer the whole amount from the rail's clearing account, and the payment's own entry is no part of it.
     */
    @Test
    void theTrailOfAReturnAloneLeavesItsPaymentOut() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        chargeAFee(api, 1000);
        TestOrg.Wallet merchant = organization.wallet("merchant");
        UUID payment = Scenario.pay(api, Scenario.mobileKey(api, merchant), 100_000);
        JsonNode credited = api.get("/api/v1/payments/" + payment).expect(200).json();
        long net = credited.at("/charges/net").asLong();
        long fee = 0;
        for (JsonNode charge : credited.at("/charges/items")) {
            fee += "fee".equals(charge.get("concept").asString())
                    ? charge.get("amount").asLong()
                    : 0;
        }
        assertThat(fee).as("the fee the payment was charged").isPositive();
        UUID paymentEntry = UUID.fromString(credited.get("entryId").asString());
        JsonNode returned = api.post(
                        "/api/v1/payments/" + payment + "/return",
                        Map.of("reason", "requested_by_holder"),
                        Keys.fresh())
                .expect(200)
                .json()
                .get("latestReturn");
        assertThat(returned.get("status").asString()).isEqualTo("completed");
        UUID returnId = UUID.fromString(returned.get("id").asString());
        UUID hold = UUID.fromString(returned.get("holdId").asString());
        UUID capture = UUID.fromString(returned.get("entryId").asString());
        UUID charges = UUID.fromString(returned.get("chargesEntryId").asString());

        JsonNode alone = trail(api, "payment_return:" + returnId);
        assertThat(entryIds(alone)).containsExactly(charges);
        assertThat(kinds(alone)).containsExactly("payment_return");
        JsonNode whole = trail(api, "payment_return:" + returnId, "hold:" + hold);
        assertThat(entryIds(whole)).containsExactlyInAnyOrder(capture, charges).doesNotContain(paymentEntry);
        assertEffect(whole, organization.account("rail_clearing"), -100_000, "decrease");
        assertEffect(whole, merchant.accountId(), -net, "decrease");
        assertEffect(whole, organization.account("fee_income"), -fee, "decrease");
        assertBalanced(whole, 100_000);
        Invariants.hold(organization.id);
    }

    @Test
    void theTrailOfAnAdjustmentIsTheEntryItsApprovalRecorded() {
        Reconciled reconciled = reconciledWithTwoDifferences(7_777);
        TestOrg organization = reconciled.organization();
        Api operator = organization.member(Role.OPERATOR);
        Api admin = organization.member(Role.ADMIN);
        UUID adjustment = operator.post(
                        "/api/v1/reconciliation/differences/" + reconciled.phantom() + "/adjustments",
                        Map.of("note", "Adjust the synthetic phantom line"),
                        Keys.fresh())
                .expect(201)
                .id();
        UUID entry = UUID.fromString(admin.post(
                        "/api/v1/reconciliation/adjustments/" + adjustment + "/approve",
                        Map.of("note", "Approved"),
                        Keys.fresh())
                .expect(200)
                .string("/entryId"));
        JsonNode trail = trail(reconciled.api(), "reconciliation_resolution:" + adjustment);
        assertThat(entryIds(trail)).containsExactly(entry);
        assertThat(kinds(trail)).containsExactly("reconciliation_adjustment");
        assertThat(trail.at("/entries/0/origin/id").asString()).isEqualTo(adjustment.toString());
        assertThat(trail.at("/entries/0/reversible").asBoolean())
                .as("undone only by reconciliation")
                .isFalse();
        assertEffect(trail, organization.account("rail_clearing"), 7_777, "increase");
        assertEffect(trail, organization.account("unidentified_rail_funds"), 7_777, "increase");
        assertBalanced(trail, 7_777);
        Invariants.hold(organization.id);
    }

    @Test
    void aTrailOfMoreThanTwentyOriginsOrOfAnOriginWithoutItsTypeAndIdentifierIsRefused() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        List<String> origins = new ArrayList<>();
        for (int index = 0; index <= TRAIL_ORIGINS; index++) {
            origins.add("payout:" + UUID.randomUUID());
        }
        for (String path : List.of(
                trailPath(origins), trailPath(List.of("payout")), trailPath(List.of("payout:not-an-identifier")))) {
            Api.Reply refused = api.get(path);
            assertThat(refused.status()).as(refused.text()).isEqualTo(400);
            assertThat(refused.problem()).isEqualTo("invalid-parameter");
            assertThat(refused.string("/parameter")).isEqualTo("origin");
        }
        JsonNode twenty = api.get(trailPath(origins.subList(0, TRAIL_ORIGINS)))
                .expect(200)
                .json();
        assertThat(twenty.get("entries").size()).isZero();
        assertThat(twenty.get("netEffect").size()).isZero();
        assertThat(twenty.get("checks").size()).isZero();
    }

    @Test
    void theExplorerFiltersEntriesByWhoRecordedThemPersonTokenOrSystem() {
        TestOrg organization = TestOrg.create();
        Api owner = organization.owner();
        Api.Reply created = owner.post(
                        "/api/v1/organization/tokens",
                        Map.of(
                                "name",
                                "Synthetic recorder "
                                        + UUID.randomUUID().toString().substring(0, 8),
                                "scopes",
                                List.of("entries.view", "entries.record")))
                .expect(201);
        UUID tokenId = created.id();
        Api token = Api.token(created.string("/secret"), organization.id);
        UUID bank = organization.account("payout_bank");
        UUID capital = organization.account("capital");
        UUID byToken = token.post(
                        "/api/v1/entries", TestOrg.entryBody("Recorded by a token", bank, capital, 3_000), Keys.fresh())
                .expect(201)
                .id();
        UUID byPerson = owner.post(
                        "/api/v1/entries", TestOrg.entryBody("Recorded in person", bank, capital, 4_000), Keys.fresh())
                .expect(201)
                .id();
        Api api = organization.api();
        UUID payment = Scenario.pay(api, Scenario.mobileKey(api, organization.wallet("customer")), 25_000);
        UUID bySystem = UUID.fromString(
                api.get("/api/v1/payments/" + payment).expect(200).string("/entryId"));

        assertThat(listed(token, "recordedByKind=person")).containsExactly(byPerson);
        assertThat(listed(token, "recordedByKind=token")).containsExactly(byToken);
        assertThat(listed(token, "recordedByKind=system")).containsExactly(bySystem);
        assertThat(listed(token, "recordedBy=" + organization.ownerId)).containsExactly(byPerson);
        assertThat(listed(token, "recordedBy=" + tokenId)).containsExactly(byToken);
        assertThat(listed(token, "recordedBy=" + Actors.SYSTEM)).containsExactly(bySystem);
        assertThat(listed(token, "recordedByKind=token&recordedBy=" + organization.ownerId))
                .isEmpty();
        Map<UUID, String> kinds = Map.of(byPerson, "person", byToken, "token", bySystem, "system");
        for (JsonNode item : token.get("/api/v1/entries?limit=200").expect(200).at("/items")) {
            UUID id = UUID.fromString(item.get("id").asString());
            assertThat(item.get("recordedByKind").asString()).as("entry " + id).isEqualTo(kinds.get(id));
        }
        Api.Reply unknown = token.get("/api/v1/entries?recordedByKind=robot");
        assertThat(unknown.status()).as(unknown.text()).isEqualTo(400);
        assertThat(unknown.problem()).isEqualTo("invalid-parameter");
        assertThat(unknown.string("/parameter")).isEqualTo("recordedByKind");
    }

    /**
     * A process that took the organization's evaluation and died leaves it taken: whoever asks is told it is busy and
     * since when, until the lease runs out; then the next request takes it over and evaluates. The dead process's
     * claim is written by SQL and, if anything is left of it, cleared in the end.
     */
    @Test
    void anEvaluationLeftByADeadProcessIsTakenOverOnceItsLeaseRunsOut() throws SQLException {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        organization.fund(organization.wallet("customer"), 15_000);
        TestEvents.publish();
        Duration lease = TestApplication.bean(InvariantSettings.class).lease();
        Instant since = TestApplication.CLOCK.instant().truncatedTo(ChronoUnit.MILLIS);
        try (Tamper tamper = Tamper.open()) {
            assertThat(tamper.update("""
                    INSERT INTO common.invariant_evaluations (organization_id, running_since, running_trigger)
                    VALUES (?, ?, 'job')
                    ON CONFLICT (organization_id) DO UPDATE SET running_since = EXCLUDED.running_since,
                        running_trigger = EXCLUDED.running_trigger""", organization.id, since)).isEqualTo(1);
        }
        try {
            JsonNode busy =
                    api.post("/api/v1/invariants/evaluations", null).expect(202).json();
            assertThat(instant(busy.at("/evaluation/runningSince"))).isEqualTo(since);
            assertThat(busy.at("/evaluation/runningTrigger").asString()).isEqualTo("job");
            for (JsonNode rule : busy.get("rules")) {
                assertThat(rule.get("status").asString()).as("none was started").isEqualTo("not_evaluated");
            }
            TestApplication.CLOCK.advance(lease.plusSeconds(1));
            JsonNode taken =
                    api.post("/api/v1/invariants/evaluations", null).expect(200).json();
            assertThat(absent(taken.at("/evaluation/runningSince")))
                    .as("released when it ended")
                    .isTrue();
            assertThat(taken.at("/evaluation/trigger").asString()).isEqualTo("request");
            assertThat(instant(taken.at("/evaluation/startedAt"))).isAfter(since.plus(lease));
            assertThat(taken.get("failing").asLong()).isZero();
            for (JsonNode rule : taken.get("rules")) {
                assertThat(rule.get("status").asString())
                        .as(rule.get("invariant").asString())
                        .isNotEqualTo("not_evaluated");
            }
        } finally {
            try (Tamper tamper = Tamper.open()) {
                tamper.update(
                        "UPDATE common.invariant_evaluations SET running_since = NULL, running_trigger = NULL "
                                + "WHERE organization_id = ? AND running_since = ?",
                        organization.id,
                        since);
            }
        }
    }

    /**
     * Eight days of a customer wallet, the clock standing still at whole hours of the cutoffs' time zone: a payment
     * on the first day at 10:00; another on the eighth at 10:00; a third at 12:00 with a refund of it and a payout.
     * The last seven days leave the first payment out, the last thirty take all three, each operation lands in its
     * hour of the last 24 and in its day, and the days start at the organization's first movement.
     */
    @Test
    void theActivityCountsEachOperationInItsPeriodsItsHourAndItsDay() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        giveDocument(api, wallet, "cc", "9990000123");
        String key = Scenario.mobileKey(api, wallet);
        UUID destination = destination(api, wallet);
        ZoneId zone = ZoneId.of(setting("ledger.payouts.cutoff-zone", String.class, "America/Bogota"));
        ZonedDateTime soon =
                TestApplication.CLOCK.instant().plus(Duration.ofHours(1)).atZone(zone);
        ZonedDateTime morning = soon.truncatedTo(ChronoUnit.DAYS).withHour(10);
        if (!morning.isAfter(soon)) {
            morning = morning.plusDays(1);
        }
        Instant first;
        Instant second;
        Instant third;
        JsonNode activity;
        try {
            first = TestApplication.CLOCK.freezeAt(morning.toInstant());
            Scenario.pay(api, key, 111_000);
            TestApplication.CLOCK.advance(Duration.ofDays(7));
            second = TestApplication.CLOCK.instant();
            Scenario.pay(api, key, 222_000);
            TestApplication.CLOCK.advance(Duration.ofHours(2));
            third = TestApplication.CLOCK.instant();
            UUID refunded = Scenario.pay(api, key, 333_000);
            assertThat(api.post(
                                    "/api/v1/payments/" + refunded + "/refunds",
                                    Map.of("amount", 44_000, "reason", "goods_returned"),
                                    Keys.fresh())
                            .expect(201)
                            .string("/status"))
                    .isEqualTo("completed");
            payout(api, wallet, destination, 150_000);
            TestEvents.publish();
            activity = api.get("/api/v1/movements/activity").expect(200).json();
        } finally {
            TestApplication.CLOCK.resume();
        }
        assertThat(activity.get("timeZone").asString()).isEqualTo(zone.getId());
        assertThat(activity.at("/projection/missingLines").asLong()).isZero();
        Instant firstDay = first.atZone(zone).truncatedTo(ChronoUnit.DAYS).toInstant();
        Instant lastDay = third.atZone(zone).truncatedTo(ChronoUnit.DAYS).toInstant();
        JsonNode today = period(activity, "today");
        assertThat(instant(today.get("from"))).isEqualTo(lastDay);
        for (JsonNode recent : List.of(today, period(activity, "last_7_days"))) {
            assertFigure(recent, "paymentsReceived", 2, 222_000 + 333_000);
            assertFigure(recent, "refunds", 1, 44_000);
            assertFigure(recent, "payoutsRequested", 1, 150_000);
        }
        JsonNode month = period(activity, "last_30_days");
        assertFigure(month, "paymentsReceived", 3, 111_000 + 222_000 + 333_000);
        assertFigure(month, "refunds", 1, 44_000);
        assertFigure(month, "payoutsRequested", 1, 150_000);

        Map<Instant, JsonNode> hours = byStart(activity.get("hourly"));
        assertThat(hours).hasSize(24);
        assertThat(hours.keySet().iterator().next()).isEqualTo(third.minus(Duration.ofHours(23)));
        assertFigure(hours.get(second), "paymentsReceived", 1, 222_000);
        assertFigure(hours.get(third), "paymentsReceived", 1, 333_000);
        assertFigure(hours.get(third), "refunds", 1, 44_000);
        assertFigure(hours.get(third), "payoutsRequested", 1, 150_000);
        assertNothingElse(hours, List.of(second, third));

        Map<Instant, JsonNode> days = byStart(activity.get("daily"));
        assertThat(days).as("no day before the first movement is made up").hasSize(8);
        assertThat(days.keySet().iterator().next()).isEqualTo(firstDay);
        assertFigure(days.get(firstDay), "paymentsReceived", 1, 111_000);
        assertFigure(days.get(lastDay), "paymentsReceived", 2, 222_000 + 333_000);
        assertFigure(days.get(lastDay), "refunds", 1, 44_000);
        assertFigure(days.get(lastDay), "payoutsRequested", 1, 150_000);
        assertNothingElse(days, List.of(firstDay, lastDay));
        Invariants.hold(organization.id);
    }

    @Test
    void attentionCountsEntriesWaitingForASealOnlyPastTheMargin() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        Duration margin = setting("ledger.seals.late-entry-margin", Duration.class, Duration.ofMinutes(1));
        UUID entry = organization.entry(organization.account("payout_bank"), organization.account("capital"), 6_000);
        Instant recordedAt =
                Instant.parse(api.get("/api/v1/entries/" + entry).expect(200).string("/recordedAt"));
        assertThat(count(attention(api), "entries_waiting_for_seal"))
                .as("within the margin")
                .isZero();
        TestApplication.CLOCK.advance(margin.plusSeconds(1));
        JsonNode late = item(attention(api), "entries_waiting_for_seal");
        assertThat(late.get("count").asLong()).isEqualTo(1);
        assertThat(instant(late.get("since"))).isEqualTo(recordedAt);
        api.post("/api/v1/seals", null).expect(200);
        assertThat(count(attention(api), "entries_waiting_for_seal"))
                .as("sealed")
                .isZero();
    }

    @Test
    void attentionCountsTokensExpiringWithinItsWindowOnlyForPeopleWhoSeeTokens() {
        TestOrg organization = TestOrg.create();
        Api owner = organization.owner();
        Duration within = setting("ledger.dashboard.tokens-expiring-within", Duration.class, Duration.ofDays(7));
        Instant now = TestApplication.CLOCK.instant().truncatedTo(ChronoUnit.MILLIS);
        Instant soon = now.plus(Duration.ofDays(2));
        createToken(owner, "Expires soon", soon).expect(201);
        createToken(owner, "Expires after the window", now.plus(within).plus(Duration.ofDays(3)))
                .expect(201);
        createToken(owner, "Never expires", null).expect(201);
        UUID revoked = createToken(owner, "Revoked before it expires", now.plus(Duration.ofDays(1)))
                .expect(201)
                .id();
        owner.post("/api/v1/organization/tokens/" + revoked + "/revoke", null).expect(200);
        JsonNode expiring = item(attention(owner), "tokens_expiring");
        assertThat(expiring.get("count").asLong()).isEqualTo(1);
        assertThat(instant(expiring.get("since"))).isEqualTo(soon);
        assertThat(item(attention(organization.member(Role.VIEWER)), "tokens_expiring"))
                .as("a viewer")
                .isNull();
        assertThat(item(attention(organization.api()), "tokens_expiring"))
                .as("a token")
                .isNull();
    }

    /** Disabling a destination by hand ends the deliveries that waited for it as failed. */
    @Test
    void attentionCountsDisabledDestinationsAndTheDeliveriesThatEndedFailed() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        WebhookReceiver receiver = WebhookReceiver.start();
        try {
            String key = Scenario.mobileKey(api, organization.wallet("customer"));
            UUID webhook = api.post(
                            "/api/v1/webhooks",
                            Map.of(
                                    "url",
                                    receiver.url(),
                                    "description",
                                    "Synthetic destination disabled by hand",
                                    "eventTypes",
                                    List.of("payment.completed")),
                            Keys.fresh())
                    .expect(201)
                    .id();
            assertThat(count(attention(api), "webhook_destinations_disabled")).isZero();
            assertThat(count(attention(api), "webhook_deliveries_failed")).isZero();
            Scenario.pay(api, key, 31_000);
            Scenario.pay(api, key, 32_000);
            TestEvents.publish();
            String deliveries = "/api/v1/webhooks/" + webhook + "/deliveries?status=";
            assertThat(api.get(deliveries + "pending").expect(200).at("/items").size())
                    .isEqualTo(2);
            JsonNode disabled = api.post("/api/v1/webhooks/" + webhook + "/disable", null)
                    .expect(200)
                    .json();
            assertThat(disabled.get("status").asString()).isEqualTo("disabled");
            assertThat(disabled.get("disabledReason").asString()).isEqualTo("by_member");
            assertThat(api.get(deliveries + "failed").expect(200).at("/items").size())
                    .as("what waited")
                    .isEqualTo(2);
            assertThat(count(attention(api), "webhook_destinations_disabled")).isEqualTo(1);
            assertThat(count(attention(api), "webhook_deliveries_failed")).isEqualTo(2);
        } finally {
            receiver.stop();
        }
    }

    /**
     * A payout is late in transit once it was requested before the cutoff before the last one; the ledger counts the
     * product's own cutoffs (Monday to Friday), so four days and an hour always pass two of them.
     */
    @Test
    void attentionCountsPayoutsInTransitPastOneBankClose() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        giveDocument(api, wallet, "cc", "9990000123");
        organization.fund(wallet, 1_000_000);
        Scenario.mobileKey(api, wallet);
        UUID payout = payout(api, wallet, destination(api, wallet), 150_000);
        api.post("/api/v1/payouts/batches", null).expect(201);
        Jobs.exchangeWithTheBank();
        JsonNode sent = api.get("/api/v1/payouts/" + payout).expect(200).json();
        assertThat(sent.get("status").asString()).isEqualTo("sent");
        assertThat(count(attention(api), "payouts_late")).as("just sent").isZero();
        TestApplication.CLOCK.advance(Duration.ofDays(4).plusHours(1));
        JsonNode late = item(attention(api), "payouts_late");
        assertThat(late.get("count").asLong()).isEqualTo(1);
        assertThat(instant(late.get("since"))).isEqualTo(instant(sent.get("requestedAt")));
        String participant = TestApplication.bean(TestRail.class).participantOf(organization.id);
        TestApplication.bean(TestBank.class).close(participant, Map.of());
        Jobs.exchangeWithTheBank();
        assertThat(api.get("/api/v1/payouts/" + payout).expect(200).string("/status"))
                .isEqualTo("paid");
        assertThat(count(attention(api), "payouts_late"))
                .as("answered by the bank")
                .isZero();
        Invariants.hold(organization.id);
    }

    @Test
    void theHealthMarksTheOutboxForAttentionAndThenBadAsItsOldestEventAges() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID bank = organization.account("payout_bank");
        UUID capital = organization.account("capital");
        TestEvents.publish();
        JsonNode calm = health(api);
        assertThat(calm.at("/outbox/pending").asLong()).isZero();
        assertThat(calm.at("/outbox/state").asString()).isEqualTo("ok");
        long attention = calm.at("/thresholds/outboxAttentionSeconds").asLong();
        long bad = calm.at("/thresholds/outboxBadSeconds").asLong();
        organization.entry(bank, capital, 7_000);
        JsonNode waiting = health(api);
        assertThat(waiting.at("/outbox/pending").asLong()).isPositive();
        assertThat(waiting.at("/outbox/state").asString()).as("just written").isEqualTo("ok");
        TestApplication.CLOCK.advance(Duration.ofSeconds(attention + 1));
        assertThat(health(api).at("/outbox/state").asString()).isEqualTo("attention");
        TestApplication.CLOCK.advance(Duration.ofSeconds(bad - attention));
        JsonNode late = health(api);
        assertThat(late.at("/outbox/state").asString()).isEqualTo("bad");
        assertThat(late.get("state").asString()).as("the worst part decides").isEqualTo("bad");
        assertThat(late.at("/outbox/oldestPendingAgeSeconds").asDouble()).isGreaterThanOrEqualTo((double) bad);
        TestEvents.publish();
        JsonNode drained = health(api);
        assertThat(drained.at("/outbox/pending").asLong()).isZero();
        assertThat(drained.at("/outbox/state").asString()).isEqualTo("ok");
    }

    /**
     * A run of balance folding that ends with an error, told by the job's own observation as every run is: the health
     * shows the job failed last, with the class of the failure, until a run ends well again. Its state is attention
     * while nothing is pending; pending work left by other tests may make it worse, never better.
     */
    @Test
    void theHealthShowsAJobWhoseLastRunFailedUntilARunEndsWell() {
        Api api = TestOrg.create().api();
        JobStatusMonitor monitor = TestApplication.bean(JobStatusMonitor.class);
        ObservationRegistry observations = TestApplication.bean(ObservationRegistry.class);
        try {
            Jobs.foldBalances();
            TestApplication.CLOCK.advance(Duration.ofSeconds(1));
            assertThatThrownBy(() -> Observation.createNotStarted("ledger.balances.fold", observations)
                            .observe(() -> {
                                throw new IllegalStateException("A synthetic failure of one run of the job");
                            }))
                    .isInstanceOf(IllegalStateException.class);
            monitor.measure();
            JsonNode folding = job(health(api), "balance-folding");
            assertThat(folding.get("lastFailure").asString()).isEqualTo("IllegalStateException");
            assertThat(instant(folding.get("lastFailedAt"))).isAfter(instant(folding.get("lastSucceededAt")));
            assertThat(folding.get("stale").asBoolean()).isFalse();
            assertThat(folding.get("state").asString()).isIn("attention", "bad");
            if (folding.get("pending").asLong() == 0) {
                assertThat(folding.get("state").asString()).isEqualTo("attention");
            }
        } finally {
            TestApplication.CLOCK.advance(Duration.ofSeconds(1));
            Jobs.foldBalances();
            monitor.measure();
        }
        JsonNode recovered = job(health(api), "balance-folding");
        assertThat(instant(recovered.get("lastSucceededAt"))).isAfter(instant(recovered.get("lastFailedAt")));
        if (recovered.get("pending").asLong() == 0) {
            assertThat(recovered.get("state").asString()).isEqualTo("ok");
        }
    }

    /**
     * A run of the sealing job in which one organization's seal fails, here because its chain's head was made, by SQL,
     * to name a seal that does not exist: the run seals the others and counts as failed, so the health shows the job
     * failed last, with the class of the failure, until a run seals every organization again. Before, the job caught
     * the failure and recorded the run as finished well.
     */
    @Test
    void theHealthShowsTheSealingJobFailedWhenAnOrganizationsSealFails() throws SQLException {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        organization.fund(organization.wallet("customer"), 25_000);
        JobStatusMonitor monitor = TestApplication.bean(JobStatusMonitor.class);
        Jobs.seal();
        organization.fund(organization.wallet("customer"), 5_000);
        long sealedBefore = sealNumber(organization.id);
        try (Tamper tamper = Tamper.open()) {
            assertThat(tamper.update("""
                            UPDATE ledger.seal_chains SET last_number = last_number + 7,
                                last_chain_sha256 = decode(repeat('00', 32), 'hex'), last_sealed_at = ?
                            WHERE organization_id = ?""", TestApplication.CLOCK.instant(), organization.id))
                    .isEqualTo(1);
            try {
                TestApplication.CLOCK.advance(Duration.ofSeconds(1));
                Jobs.seal();
                monitor.measure();
                JsonNode sealing = job(health(api), "sealing");
                assertThat(sealing.get("lastFailure").asString())
                        .as("the class of the failure")
                        .isNotBlank();
                assertThat(instant(sealing.get("lastFailedAt")))
                        .as("the failed run")
                        .isNotNull();
                if (!absent(sealing.get("lastSucceededAt"))) {
                    assertThat(instant(sealing.get("lastFailedAt"))).isAfter(instant(sealing.get("lastSucceededAt")));
                }
                assertThat(sealing.get("state").asString()).isIn("attention", "bad");
            } finally {
                tamper.update("""
                        UPDATE ledger.seal_chains c SET last_number = s.number, last_chain_sha256 = s.chain_sha256,
                            last_sealed_at = s.sealed_at
                        FROM ledger.seals s
                        WHERE c.organization_id = ? AND s.organization_id = c.organization_id AND s.number = ?""", organization.id, sealedBefore);
            }
        }
        TestApplication.CLOCK.advance(Duration.ofSeconds(1));
        Jobs.seal();
        monitor.measure();
        JsonNode recovered = job(health(api), "sealing");
        assertThat(instant(recovered.get("lastSucceededAt"))).isAfter(instant(recovered.get("lastFailedAt")));
        assertThat(sealNumber(organization.id))
                .as("the waiting entry, sealed once the chain is whole")
                .isGreaterThan(sealedBefore);
    }

    private static long sealNumber(UUID organizationId) {
        return TestApplication.jdbc()
                .sql("SELECT last_number FROM ledger.seal_chains WHERE organization_id = :org")
                .param("org", organizationId)
                .query(Long.class)
                .single();
    }

    /**
     * The movements projection marked as rebuilding, as the worker's consumer marks it (its state row written by SQL
     * and put back): its rule cannot be evaluated, with the reason projection_rebuilding, and the health says so.
     */
    @Test
    void aProjectionBeingRebuiltLeavesItsRuleNotEvaluableWithItsReason() throws SQLException {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        organization.fund(organization.wallet("customer"), 40_000);
        TestEvents.publish();
        ProjectionState kept = projectionState();
        try (Tamper tamper = Tamper.open()) {
            assertThat(tamper.update("""
                    UPDATE ledger.movements_projection SET status = 'rebuilding', rebuild_started_at = ?,
                        rebuild_finished_at = NULL, rebuild_targets = ?
                    WHERE name = 'movements'""", TestApplication.CLOCK.instant(), "0:0"))
                    .isEqualTo(1);
            try {
                JsonNode evaluated = api.post("/api/v1/invariants/evaluations", null)
                        .expect(200)
                        .json();
                JsonNode rule = rule(evaluated, "projection-matches-ledger");
                assertThat(rule.get("status").asString()).isEqualTo("not_evaluable");
                assertThat(rule.get("reason").asString()).isEqualTo("projection_rebuilding");
                assertThat(rule.at("/figures/generation").asInt()).isEqualTo(kept.generation());
                assertThat(evaluated.get("failing").asLong()).isZero();
                JsonNode projection = health(api).at("/projections/0");
                assertThat(projection.get("status").asString()).isEqualTo("rebuilding");
                assertThat(projection.get("state").asString()).isEqualTo("attention");
            } finally {
                assertThat(tamper.update("""
                        UPDATE ledger.movements_projection SET status = ?, rebuild_started_at = ?,
                            rebuild_finished_at = ?, rebuild_targets = ?
                        WHERE name = 'movements'""", kept.status(), kept.startedAt(), kept.finishedAt(), kept.targets()))
                        .isEqualTo(1);
            }
        }
        assertThat(health(api).at("/projections/0/status").asString()).isEqualTo(kept.status());
        Invariants.hold(organization.id);
    }

    @Test
    void reconciliationIsExplainedInAnEnrolledOrganizationWithDifferencesOpen() {
        Reconciled reconciled = reconciledWithTwoDifferences(9_999);
        Api api = reconciled.api();
        JsonNode open = api.get("/api/v1/reconciliation/differences?status=open")
                .expect(200)
                .at("/items");
        assertThat(open.size()).isEqualTo(2);
        long openAmount = 0;
        Instant oldest = null;
        for (JsonNode difference : open) {
            openAmount += difference.get("amount").asLong();
            Instant openedAt = instant(difference.get("openedAt"));
            oldest = oldest == null || openedAt.isBefore(oldest) ? openedAt : oldest;
        }
        JsonNode evaluated =
                api.post("/api/v1/invariants/evaluations", null).expect(200).json();
        JsonNode rule = rule(evaluated, "reconciliation-explained");
        assertThat(rule.get("status").asString()).as(rule.toString()).isEqualTo("holds");
        assertThat(absent(rule.get("note"))).as("enrolled, with a file").isTrue();
        assertThat(rule.at("/figures/enrolled").asLong()).isEqualTo(1);
        assertThat(rule.at("/figures/openDifferences").asLong()).isEqualTo(2);
        assertThat(rule.at("/figures/openAmount").asLong()).isEqualTo(openAmount);
        assertThat(rule.at("/figures/unexplained").asLong()).isZero();
        JsonNode proof = api.get("/api/v1/reconciliation/proof").expect(200).json();
        assertThat(proof.get("holds").asBoolean()).isTrue();
        assertThat(proof.get("openDifferences").asLong()).isEqualTo(2);
        assertThat(proof.get("openAmount").asLong()).isEqualTo(openAmount);
        assertThat(proof.get("unexplained").asLong()).isZero();
        JsonNode differences = item(attention(api), "differences_open");
        assertThat(differences.get("count").asLong()).isEqualTo(2);
        assertThat(instant(differences.get("since"))).isEqualTo(oldest);
        assertThat(count(attention(api), "adjustments_pending")).isZero();
        Invariants.hold(reconciled.organization().id);
    }

    @Test
    void aFlowInDollarsBalancesOnItsOwnAndIsNeverAddedToPesos() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID bank = accountIn(organization, "payout_bank", "USD");
        UUID costs = accountIn(organization, "bank_costs", "USD");
        UUID pesoBank = organization.account("payout_bank");
        UUID capital = organization.account("capital");
        DollarWallet customer = dollarWallet(api, "customer");
        DollarWallet merchant = dollarWallet(api, "merchant");
        Instant from =
                TestApplication.CLOCK.instant().truncatedTo(ChronoUnit.MILLIS).minusSeconds(1);

        api.post(
                        "/api/v1/entries",
                        entry(
                                "Synthetic dollars into a wallet",
                                List.of(
                                        line(bank, "debit", 250_000, "USD"),
                                        line(customer.accountId(), "credit", 250_000, "USD"))),
                        Keys.fresh())
                .expect(201);
        UUID captured = dollarHold(api, customer.accountId(), 100_000);
        api.post(
                        "/api/v1/holds/" + captured + "/capture",
                        Map.of(
                                "amount",
                                60_000,
                                "destinations",
                                List.of(Map.of("accountId", merchant.accountId(), "amount", 60_000))),
                        Keys.fresh())
                .expect(200);
        dollarHold(api, customer.accountId(), 30_000);
        Api.Reply mixed = api.post(
                        "/api/v1/entries",
                        entry(
                                "Synthetic pesos and dollars in one entry",
                                List.of(
                                        line(pesoBank, "debit", 5_000, "COP"), line(capital, "credit", 5_000, "COP"),
                                        line(costs, "debit", 1_000, "USD"), line(bank, "credit", 1_000, "USD"))),
                        Keys.fresh())
                .expect(201);
        assertThat(mixed.at("/totals").size()).isEqualTo(2);
        assertThat(mixed.at("/checks").size()).isEqualTo(2);
        for (JsonNode check : mixed.at("/checks")) {
            assertThat(check.get("balanced").asBoolean()).as(check.toString()).isTrue();
        }

        Footprint before = Footprint.of(organization.id);
        Api.Reply mismatch = api.post(
                "/api/v1/entries",
                entry(
                        "A dollar line on an account in pesos",
                        List.of(line(pesoBank, "debit", 1_000, "USD"), line(bank, "credit", 1_000, "USD"))),
                Keys.fresh());
        assertThat(mismatch.status()).as(mismatch.text()).isEqualTo(422);
        assertThat(mismatch.problem()).isEqualTo("currency-mismatch");
        assertThat(mismatch.string("/accountCurrency")).isEqualTo("COP");
        Api.Reply unbalanced = api.post(
                "/api/v1/entries",
                entry(
                        "Balanced in pesos, not in dollars",
                        List.of(
                                line(pesoBank, "debit", 5_000, "COP"), line(capital, "credit", 5_000, "COP"),
                                line(costs, "debit", 1_000, "USD"), line(bank, "credit", 999, "USD"))),
                Keys.fresh());
        assertThat(unbalanced.status()).as(unbalanced.text()).isEqualTo(422);
        assertThat(unbalanced.problem()).isEqualTo("entry-unbalanced");
        assertThat(unbalanced.string("/currency")).isEqualTo("USD");
        assertThat(Footprint.of(organization.id)).as("nothing written").isEqualTo(before);

        JsonNode dollars = api.get("/api/v1/reports/trial-balance?currency=USD&from=" + from)
                .expect(200)
                .json();
        assertThat(dollars.get("balanced").asBoolean())
                .as(dollars.get("checks").toString())
                .isTrue();
        assertThat(dollars.get("totalDebits").asLong()).isEqualTo(311_000);
        assertThat(dollars.get("totalCredits").asLong()).isEqualTo(311_000);
        assertThat(row(dollars, bank).get("closingBalance").asLong()).isEqualTo(249_000);
        assertThat(row(dollars, customer.accountId()).get("closingBalance").asLong())
                .isEqualTo(190_000);
        assertThat(row(dollars, merchant.accountId()).get("closingBalance").asLong())
                .isEqualTo(60_000);
        assertThat(row(dollars, costs).get("closingBalance").asLong()).isEqualTo(1_000);
        JsonNode pesos = api.get("/api/v1/reports/trial-balance?currency=COP&from=" + from)
                .expect(200)
                .json();
        assertThat(pesos.get("balanced").asBoolean()).isTrue();
        assertThat(pesos.get("totalDebits").asLong())
                .as("only the pesos of the mixed entry")
                .isEqualTo(5_000);
        for (UUID dollar : List.of(bank, costs, customer.accountId(), merchant.accountId())) {
            assertThat(row(pesos, dollar))
                    .as("an account in dollars in the report in pesos")
                    .isNull();
        }

        TestEvents.publish();
        JsonNode statement = api.get("/api/v1/reports/statement?walletId=" + customer.id() + "&from=" + from)
                .expect(200)
                .json();
        assertThat(statement.get("currency").asString()).isEqualTo("USD");
        assertThat(statement.get("movements").asLong()).isEqualTo(2);
        assertThat(statement.get("closingBalance").asLong()).isEqualTo(190_000);
        assertThat(statement.at("/check/holds").asBoolean()).isTrue();

        JsonNode balance = api.get("/api/v1/balance").expect(200).json();
        JsonNode inDollars = currency(balance, "USD");
        assertThat(position(inDollars, "payout_bank").get("balance").asLong()).isEqualTo(249_000);
        JsonNode customers = position(inDollars, "customer_wallets");
        assertThat(customers.get("balance").asLong()).isEqualTo(190_000);
        assertThat(customers.get("held").asLong()).isEqualTo(30_000);
        assertThat(customers.get("available").asLong()).isEqualTo(160_000);
        assertThat(position(inDollars, "merchant_wallets").get("balance").asLong())
                .isEqualTo(60_000);
        assertThat(position(inDollars, "expenses").get("balance").asLong()).isEqualTo(1_000);
        assertThat(inDollars.at("/equation/holds").asBoolean())
                .as(inDollars.get("equation").toString())
                .isTrue();
        assertThat(inDollars.at("/customerFunds/owed").asLong()).isEqualTo(250_000);
        assertThat(inDollars.at("/customerFunds/payoutBank").asLong()).isEqualTo(249_000);
        JsonNode inPesos = currency(balance, "COP");
        assertThat(position(inPesos, "payout_bank").get("balance").asLong()).isEqualTo(5_000);
        assertThat(position(inPesos, "customer_wallets").get("balance").asLong())
                .isZero();
        assertThat(inPesos.at("/equation/holds").asBoolean()).isTrue();
        Invariants.hold(organization.id);
    }

    // What the tests share.

    private record SealedLedger(TestOrg organization, Api api, List<UUID> first, List<UUID> second) {}

    private record Reconciled(TestOrg organization, Api api, UUID phantom, UUID omitted) {}

    private record ProjectionState(
            String status, int generation, OffsetDateTime startedAt, OffsetDateTime finishedAt, String targets) {}

    private record DollarWallet(UUID id, UUID accountId) {}

    /** A new organization with three entries in seal 1 and three more in seal 2, whose chain verifies. */
    private static SealedLedger sealedInTwo() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID bank = organization.account("payout_bank");
        UUID capital = organization.account("capital");
        List<List<UUID>> lots = new ArrayList<>();
        for (int lot = 1; lot <= 2; lot++) {
            List<UUID> entries = new ArrayList<>();
            for (int index = 0; index < 3; index++) {
                entries.add(organization.entry(bank, capital, 10_000L * lot + index));
            }
            assertThat(api.post("/api/v1/seals", null).expect(200).number("/created/0/number"))
                    .isEqualTo(lot);
            lots.add(List.copyOf(entries));
        }
        assertThat(verify(api).get("intact").asBoolean())
                .as("the chain as it was sealed")
                .isTrue();
        return new SealedLedger(organization, api, lots.get(0), lots.get(1));
    }

    private static void assertIntactAgain(SealedLedger sealed) {
        assertThat(verify(sealed.api()).get("intact").asBoolean())
                .as("put back, the chain verifies")
                .isTrue();
        Invariants.hold(sealed.organization().id);
    }

    private static JsonNode verify(Api api) {
        return api.get("/api/v1/seals/verification").expect(200).json();
    }

    /** Each finding as "seal problem" or "seal problem entry". */
    private static List<String> findings(JsonNode verification) {
        List<String> found = new ArrayList<>();
        for (JsonNode mismatch : verification.get("mismatches")) {
            JsonNode entry = mismatch.get("entryId");
            found.add(mismatch.get("sealNumber").asLong() + " "
                    + mismatch.get("problem").asString() + (absent(entry) ? "" : " " + entry.asString()));
        }
        return found;
    }

    private static void assertSealNotFound(Api api, long number) {
        Api.Reply missing = api.get("/api/v1/seals/" + number);
        assertThat(missing.status())
                .as("seal " + number + " → " + missing.text())
                .isEqualTo(404);
        assertThat(missing.problem()).isEqualTo("seal-not-found");
    }

    /**
     * An organization of the rail with three payments, whose first settlement file leaves one out and carries a
     * phantom line of {@code phantomAmount}: two differences open, missing in the rail and missing in the ledger.
     */
    private static Reconciled reconciledWithTwoDifferences(long phantomAmount) {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String key = Scenario.mobileKey(api, organization.wallet("customer"));
        for (int index = 0; index < 3; index++) {
            Scenario.pay(api, key, 20_000L + index);
        }
        TestEvents.publish();
        String participant = TestApplication.bean(TestRail.class).participantOf(organization.id);
        SettlementDay day = SettlementDay.of(participant);
        day.omit(0);
        day.addPhantom(phantomAmount);
        day.publish();
        api.post("/api/v1/reconciliation/mailbox/read", null).expect(200);
        TestEvents.publish();
        TestApplication.CLOCK.advance(Duration.ofSeconds(6));
        Jobs.reconcile();
        TestEvents.publish();
        return new Reconciled(
                organization, api, openDifference(api, "missing_in_ledger"), openDifference(api, "missing_in_rail"));
    }

    private static UUID openDifference(Api api, String type) {
        JsonNode open = api.get("/api/v1/reconciliation/differences?status=open&type=" + type)
                .expect(200)
                .at("/items");
        assertThat(open.size()).as("open differences of type " + type).isEqualTo(1);
        return UUID.fromString(open.get(0).get("id").asString());
    }

    private static int tokenCount(Api owner) {
        return owner.get("/api/v1/organization/tokens").expect(200).at("/items").size();
    }

    /** Asks for a token with one scope, a name of its own and that expiry (none when null). */
    private static Api.Reply createToken(Api owner, String name, Instant expiresAt) {
        Map<String, Object> body = new HashMap<>();
        body.put(
                "name", "Synthetic " + name + " " + UUID.randomUUID().toString().substring(0, 8));
        body.put("scopes", List.of("entries.view"));
        if (expiresAt != null) {
            body.put("expiresAt", expiresAt.toString());
        }
        return owner.post("/api/v1/organization/tokens", body);
    }

    private static Instant lastUse(Api owner, UUID tokenId) {
        return instant(
                owner.get("/api/v1/organization/tokens/" + tokenId).expect(200).at("/lastUsedAt"));
    }

    private static List<String> permissions(Api caller) {
        return codes(caller.get("/api/v1/organization").expect(200).at("/permissions"));
    }

    private static List<String> codes(JsonNode array) {
        List<String> codes = new ArrayList<>();
        array.forEach(code -> codes.add(code.asString()));
        return codes;
    }

    private static void changeRole(TestOrg organization, UUID userId, Role role) {
        organization
                .owner()
                .patch("/api/v1/organization/members/" + userId, Map.of("role", role.code()))
                .expect(200);
    }

    private static JsonNode attention(Api reader) {
        return reader.get("/api/v1/attention").expect(200).json();
    }

    /** The attention item of that kind, or null when the reader is not sent it. */
    private static JsonNode item(JsonNode attention, String kind) {
        for (JsonNode item : attention.get("items")) {
            if (kind.equals(item.get("kind").asString())) {
                return item;
            }
        }
        return null;
    }

    private static long count(JsonNode attention, String kind) {
        JsonNode item = item(attention, kind);
        assertThat(item).as("the attention item " + kind).isNotNull();
        return item.get("count").asLong();
    }

    private static JsonNode health(Api reader) {
        return reader.get("/api/v1/health").expect(200).json();
    }

    private static JsonNode job(JsonNode health, String name) {
        for (JsonNode job : health.get("jobs")) {
            if (name.equals(job.get("job").asString())) {
                return job;
            }
        }
        throw new AssertionError("The health shows no job " + name + ": " + health.get("jobs"));
    }

    private static JsonNode rule(JsonNode invariants, String code) {
        for (JsonNode rule : invariants.get("rules")) {
            if (code.equals(rule.get("invariant").asString())) {
                return rule;
            }
        }
        throw new AssertionError("No rule " + code + " in " + invariants.get("rules"));
    }

    private static ProjectionState projectionState() {
        return TestApplication.jdbc()
                .sql("""
                        SELECT status, generation, rebuild_started_at, rebuild_finished_at, rebuild_targets
                        FROM ledger.movements_projection WHERE name = 'movements'""")
                .query((row, number) -> new ProjectionState(
                        row.getString("status"),
                        row.getInt("generation"),
                        row.getObject("rebuild_started_at", OffsetDateTime.class),
                        row.getObject("rebuild_finished_at", OffsetDateTime.class),
                        row.getString("rebuild_targets")))
                .single();
    }

    private static JsonNode trail(Api api, String... origins) {
        return api.get(trailPath(List.of(origins))).expect(200).json();
    }

    private static String trailPath(List<String> origins) {
        StringBuilder path = new StringBuilder("/api/v1/entries/trail");
        for (int index = 0; index < origins.size(); index++) {
            path.append(index == 0 ? '?' : '&').append("origin=").append(origins.get(index));
        }
        return path.toString();
    }

    private static List<UUID> entryIds(JsonNode trail) {
        List<UUID> ids = new ArrayList<>();
        trail.get("entries")
                .forEach(entry -> ids.add(UUID.fromString(entry.get("id").asString())));
        return ids;
    }

    private static List<String> kinds(JsonNode trail) {
        List<String> kinds = new ArrayList<>();
        trail.get("entries").forEach(entry -> kinds.add(entry.get("kind").asString()));
        return kinds;
    }

    /** The trail's net effect on the account: its change on the account's normal side and what that is. */
    private static void assertEffect(JsonNode trail, UUID account, long change, String effect) {
        JsonNode found = null;
        for (JsonNode tAccount : trail.get("netEffect")) {
            if (account.toString().equals(tAccount.at("/account/id").asString())) {
                found = tAccount;
            }
        }
        assertThat(found).as("the net effect on " + account).isNotNull();
        assertThat(found.get("change").asLong()).as("the change of " + account).isEqualTo(change);
        assertThat(found.get("effect").asString())
                .as("the effect on " + account)
                .isEqualTo(effect);
    }

    /** The trail moves {@code amount} on each side, in pesos only, and says it balances. */
    private static void assertBalanced(JsonNode trail, long amount) {
        JsonNode checks = trail.get("checks");
        assertThat(checks.size()).isEqualTo(1);
        assertThat(checks.get(0).get("currency").asString()).isEqualTo("COP");
        assertThat(checks.get(0).get("debits").asLong()).isEqualTo(amount);
        assertThat(checks.get(0).get("credits").asLong()).isEqualTo(amount);
        assertThat(checks.get(0).get("balanced").asBoolean()).isTrue();
    }

    private static List<UUID> listed(Api api, String filter) {
        List<UUID> ids = new ArrayList<>();
        api.get("/api/v1/entries?limit=200&" + filter)
                .expect(200)
                .at("/items")
                .forEach(item -> ids.add(UUID.fromString(item.get("id").asString())));
        return ids;
    }

    private static void chargeAFee(Api api, int rate) {
        api.post("/api/v1/pricing/fee", Map.of("rate", rate, "fixedAmount", 0), Keys.fresh())
                .expect(201);
    }

    private static void giveDocument(Api api, TestOrg.Wallet wallet, String type, String number) {
        api.put("/api/v1/wallets/" + wallet.id() + "/holder/document", Map.of("type", type, "number", number))
                .expect(200);
    }

    private static UUID destination(Api api, TestOrg.Wallet wallet) {
        return api.post(
                        "/api/v1/wallets/" + wallet.id() + "/payout-destinations",
                        Map.of("bankCode", "9001", "accountType", "savings", "accountNumber", "1234567890"),
                        Keys.fresh())
                .expect(201)
                .id();
    }

    private static UUID payout(Api api, TestOrg.Wallet wallet, UUID destination, long amount) {
        return api.post(
                        "/api/v1/payouts",
                        Map.of("walletId", wallet.id(), "destinationId", destination, "amount", amount),
                        Keys.fresh())
                .expect(201)
                .id();
    }

    /** The organization's system account of that purpose in that currency. */
    private static UUID accountIn(TestOrg organization, String purpose, String currency) {
        for (JsonNode account :
                organization.api().get("/api/v1/accounts").expect(200).at("/items")) {
            if (purpose.equals(account.path("purpose").asString(null))
                    && currency.equals(account.path("currency").asString(null))) {
                return UUID.fromString(account.get("id").asString());
            }
        }
        throw new AssertionError("The chart has no " + purpose + " account in " + currency);
    }

    private static DollarWallet dollarWallet(Api api, String kind) {
        String reference = (kind.equals("merchant") ? "MER-" : "CUS-")
                + UUID.randomUUID().toString().substring(0, 12);
        Api.Reply created = api.post(
                        "/api/v1/wallets",
                        Map.of(
                                "holder",
                                Map.of(
                                        "kind",
                                        kind,
                                        "externalReference",
                                        reference,
                                        "name",
                                        "Synthetic holder " + reference),
                                "currency",
                                "USD"))
                .expect(201);
        return new DollarWallet(created.id(), UUID.fromString(created.string("/account/id")));
    }

    private static UUID dollarHold(Api api, UUID account, long amount) {
        return api.post(
                        "/api/v1/holds",
                        Map.of(
                                "accountId",
                                account,
                                "amount",
                                amount,
                                "currency",
                                "USD",
                                "description",
                                "Synthetic hold in dollars",
                                "expiresIn",
                                3600),
                        Keys.fresh())
                .expect(201)
                .id();
    }

    private static Map<String, Object> line(UUID account, String side, long amount, String currency) {
        return Map.of("accountId", account, "side", side, "amount", amount, "currency", currency);
    }

    private static Map<String, Object> entry(String description, List<Map<String, Object>> lines) {
        return Map.of("description", description, "lines", lines);
    }

    /** The report's row of that account, or null when it has none. */
    private static JsonNode row(JsonNode report, UUID account) {
        for (JsonNode row : report.get("rows")) {
            if (account.toString().equals(row.path("accountId").asString(null))) {
                return row;
            }
        }
        return null;
    }

    private static JsonNode currency(JsonNode balance, String code) {
        for (JsonNode currency : balance.get("currencies")) {
            if (code.equals(currency.get("currency").asString())) {
                return currency;
            }
        }
        throw new AssertionError("The balance has no currency " + code);
    }

    private static JsonNode position(JsonNode currency, String purpose) {
        for (JsonNode line : currency.get("position")) {
            if (purpose.equals(line.get("purpose").asString())) {
                return line;
            }
        }
        throw new AssertionError("No line " + purpose + " in the position in " + currency.get("currency"));
    }

    private static JsonNode period(JsonNode activity, String name) {
        for (JsonNode period : activity.get("periods")) {
            if (name.equals(period.get("name").asString())) {
                return period;
            }
        }
        throw new AssertionError("The activity has no period " + name);
    }

    private static Map<Instant, JsonNode> byStart(JsonNode buckets) {
        Map<Instant, JsonNode> byStart = new LinkedHashMap<>();
        buckets.forEach(bucket -> byStart.put(instant(bucket.get("from")), bucket));
        return byStart;
    }

    /** A figure of the activity in pesos: how many operations and how much. */
    private static void assertFigure(JsonNode stretch, String figure, long count, long amount) {
        assertThat(stretch).as("a stretch of the activity with " + figure).isNotNull();
        JsonNode found = stretch.at("/currencies/COP/" + figure);
        assertThat(found.isMissingNode())
                .as(figure + " in pesos from " + stretch.get("from"))
                .isFalse();
        assertThat(found.get("count").asLong())
                .as(figure + " from " + stretch.get("from"))
                .isEqualTo(count);
        assertThat(found.get("amount").asLong())
                .as(figure + " from " + stretch.get("from"))
                .isEqualTo(amount);
    }

    private static void assertNothingElse(Map<Instant, JsonNode> buckets, List<Instant> busy) {
        buckets.forEach((start, bucket) -> {
            if (!busy.contains(start)) {
                assertThat(bucket.get("currencies").size())
                        .as("nothing happened from " + start)
                        .isZero();
            }
        });
    }

    /** The records of a CSV (RFC 4180: CRLF after every row, a field quoted when it holds a comma or a quote). */
    private static List<List<String>> records(byte[] bytes) {
        String text = new String(bytes, StandardCharsets.UTF_8);
        List<List<String>> records = new ArrayList<>();
        List<String> fields = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean quoted = false;
        for (int index = 0; index < text.length(); index++) {
            char character = text.charAt(index);
            if (quoted) {
                if (character == '"' && index + 1 < text.length() && text.charAt(index + 1) == '"') {
                    field.append('"');
                    index++;
                } else if (character == '"') {
                    quoted = false;
                } else {
                    field.append(character);
                }
            } else if (character == '"') {
                quoted = true;
            } else if (character == ',') {
                fields.add(field.toString());
                field.setLength(0);
            } else if (character == '\r' && index + 1 < text.length() && text.charAt(index + 1) == '\n') {
                fields.add(field.toString());
                field.setLength(0);
                records.add(fields);
                fields = new ArrayList<>();
                index++;
            } else {
                field.append(character);
            }
        }
        if (!field.isEmpty() || !fields.isEmpty()) {
            fields.add(field.toString());
            records.add(fields);
        }
        return records;
    }

    private static List<List<String>> ofRecord(List<List<String>> csv, String record) {
        return csv.stream().filter(fields -> record.equals(fields.getFirst())).toList();
    }

    private static long amount(Map<String, List<String>> summaries, String name) {
        assertThat(summaries).as("the summary rows").containsKey(name);
        return Long.parseLong(summaries.get(name).get(3));
    }

    private static Instant instant(JsonNode node) {
        return absent(node) ? null : Instant.parse(node.asString());
    }

    private static boolean absent(JsonNode node) {
        return node == null || node.isNull() || node.isMissingNode();
    }

    /** A setting of the tests' application, as Spring Boot binds it. */
    private static <T> T setting(String name, Class<T> type, T fallback) {
        return Binder.get(TestApplication.context().getEnvironment())
                .bind(name, type)
                .orElse(fallback);
    }

    /**
     * A connection to the test database with its triggers off for the session (foreign keys included; check
     * constraints still hold): the only way to alter what the database keeps from changing, as an attacker who
     * controls it would. Every test that uses it puts back what it changed.
     */
    private static final class Tamper implements AutoCloseable {

        private final Connection connection;

        private Tamper(Connection connection) {
            this.connection = connection;
        }

        static Tamper open() throws SQLException {
            Connection connection = TestDatabase.connect();
            try (Statement statement = connection.createStatement()) {
                statement.execute("SET session_replication_role = replica");
            } catch (SQLException refused) {
                connection.close();
                throw refused;
            }
            return new Tamper(connection);
        }

        int update(String sql, Object... values) throws SQLException {
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                for (int index = 0; index < values.length; index++) {
                    Object value = values[index];
                    if (value == null) {
                        statement.setNull(index + 1, Types.NULL);
                    } else if (value instanceof Instant instant) {
                        statement.setObject(index + 1, instant.atOffset(ZoneOffset.UTC));
                    } else {
                        statement.setObject(index + 1, value);
                    }
                }
                return statement.executeUpdate();
            }
        }

        void execute(String sql) throws SQLException {
            try (Statement statement = connection.createStatement()) {
                statement.execute(sql);
            }
        }

        @Override
        public void close() throws SQLException {
            connection.close();
        }
    }
}
