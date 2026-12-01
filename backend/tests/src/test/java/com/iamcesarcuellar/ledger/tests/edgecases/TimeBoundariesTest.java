package com.iamcesarcuellar.ledger.tests.edgecases;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Invariants;
import com.iamcesarcuellar.ledger.testing.Jobs;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.Scenario;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * Time at its edges, with the product's own clock moved by the test: the very instant of a hold's expiry (a capture a
 * millisecond before it, none at it; the worker expires it at it, not a millisecond before; a release by hand past it,
 * before the worker, ends released); the change of month in the time zone of the cutoffs (America/Bogota) in the trial
 * balance; and the change of year in the withholding summary.
 */
@Tag("edge-cases")
class TimeBoundariesTest {

    private static final ZoneId COLOMBIA = ZoneId.of("America/Bogota");

    @AfterEach
    void resume() {
        TestApplication.CLOCK.resume();
    }

    @Test
    void aHoldIsCapturedUpToTheMillisecondBeforeItsExpiryAndExpiresAtIt() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        TestOrg.Wallet merchant = organization.wallet("merchant");
        organization.fund(wallet, 1_000_000);
        Instant placed = TestApplication.CLOCK.freeze();
        UUID early = hold(api, wallet);
        UUID late = hold(api, wallet);
        UUID kept = hold(api, wallet);
        UUID released = hold(api, wallet);
        Instant expiry = placed.plusSeconds(60);
        TestApplication.CLOCK.freezeAt(expiry.minusMillis(1));
        api.post("/api/v1/holds/" + early + "/capture", capture(merchant, 100), Keys.fresh())
                .expect(200);
        Jobs.expireHolds();
        assertThat(status(api, kept))
                .as("a millisecond before its expiry it is still active")
                .isEqualTo("active");
        TestApplication.CLOCK.freezeAt(expiry);
        Api.Reply refused = api.post("/api/v1/holds/" + late + "/capture", capture(merchant, 100), Keys.fresh());
        assertThat(refused.status()).as(refused.text()).isEqualTo(409);
        assertThat(refused.problem()).isEqualTo("hold-expired");
        api.post("/api/v1/holds/" + released + "/release", null).expect(200);
        assertThat(status(api, released))
                .as("released by hand past its expiry, before the worker")
                .isEqualTo("released");
        Jobs.expireHolds();
        assertThat(status(api, kept)).as("at its expiry the worker expires it").isEqualTo("expired");
        assertThat(status(api, late)).isEqualTo("expired");
        TestApplication.CLOCK.resume();
        Invariants.hold(organization.id);
    }

    @Test
    void anEntryAtTheLastMillisecondOfAMonthInColombiaIsInThatMonthAndTheNextOneIsNot() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        Instant now = TestApplication.CLOCK.instant();
        LocalDate month = LocalDate.ofInstant(now, COLOMBIA).withDayOfMonth(1).plusMonths(1);
        Instant boundary = month.atStartOfDay(COLOMBIA).toInstant();
        TestApplication.CLOCK.freezeAt(boundary.minusMillis(1));
        organization.fund(wallet, 1_111);
        TestApplication.CLOCK.freezeAt(boundary);
        organization.fund(wallet, 2_222);
        TestApplication.CLOCK.resume();
        TestApplication.CLOCK.advance(java.time.Duration.ofSeconds(10));
        Instant start = month.minusMonths(1).atStartOfDay(COLOMBIA).toInstant();
        Instant next = month.plusMonths(1).atStartOfDay(COLOMBIA).toInstant();
        assertThat(credits(api, wallet, start, boundary))
                .as("the month that ends at the boundary")
                .isEqualTo(1_111);
        assertThat(credits(api, wallet, boundary, next))
                .as("the month that starts at it")
                .isEqualTo(2_222);
        Invariants.hold(organization.id);
    }

    @Test
    void aPaymentAtTheLastMillisecondOfAYearInColombiaIsInThatYearsSummaryAndTheNextOneIsNot() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet merchant = organization.wallet("merchant");
        api.put("/api/v1/wallets/" + merchant.id() + "/holder/document", Map.of("type", "nit", "number", "999000222-3"))
                .expect(200);
        api.post(
                        "/api/v1/pricing/agent",
                        Map.of(
                                "legalName",
                                "Synthetic agent SAS",
                                "nit",
                                "999000111-4",
                                "address",
                                "Calle 10 # 00-00 (synthetic)",
                                "city",
                                "Medellín"),
                        Keys.fresh())
                .expect(201);
        api.post(
                        "/api/v1/pricing/withholdings",
                        Map.of(
                                "tax",
                                "income",
                                "name",
                                "Income tax withholding (example)",
                                "rate",
                                1500,
                                "enabled",
                                true),
                        Keys.fresh())
                .expect(201);
        String key = Scenario.mobileKey(api, merchant);
        int year =
                LocalDate.ofInstant(TestApplication.CLOCK.instant(), COLOMBIA).getYear();
        Instant boundary = LocalDate.of(year + 1, 1, 1).atStartOfDay(COLOMBIA).toInstant();
        TestApplication.CLOCK.freezeAt(boundary.minusMillis(1));
        Scenario.pay(api, key, 100_000);
        TestApplication.CLOCK.freezeAt(boundary);
        Scenario.pay(api, key, 200_000);
        TestApplication.CLOCK.resume();
        JsonNode ending = summary(api, merchant, year);
        JsonNode starting = summary(api, merchant, year + 1);
        assertThat(ending.toString())
                .as("the year that ends at the boundary")
                .contains("100000")
                .doesNotContain("200000");
        assertThat(starting.toString())
                .as("the year that starts at it")
                .contains("200000")
                .doesNotContain("100000");
        Invariants.hold(organization.id);
    }

    private static UUID hold(Api api, TestOrg.Wallet wallet) {
        return api.post(
                        "/api/v1/holds",
                        Map.of(
                                "accountId",
                                wallet.accountId(),
                                "amount",
                                1_000,
                                "currency",
                                "COP",
                                "description",
                                "At its expiry",
                                "expiresIn",
                                60),
                        Keys.fresh())
                .expect(201)
                .id();
    }

    private static Map<String, Object> capture(TestOrg.Wallet into, long amount) {
        return Map.of(
                "amount", amount, "destinations", List.of(Map.of("accountId", into.accountId(), "amount", amount)));
    }

    private static String status(Api api, UUID hold) {
        return api.get("/api/v1/holds/" + hold).expect(200).string("/status");
    }

    private static long credits(Api api, TestOrg.Wallet wallet, Instant from, Instant to) {
        JsonNode report = api.get("/api/v1/reports/trial-balance?currency=COP&from=" + from + "&to=" + to)
                .expect(200)
                .json();
        Map<String, Long> credits = new HashMap<>();
        report.get("rows")
                .forEach(row -> credits.put(
                        row.get("accountId").asString(), row.get("credits").asLong()));
        return credits.getOrDefault(wallet.accountId().toString(), 0L);
    }

    private static JsonNode summary(Api api, TestOrg.Wallet merchant, int year) {
        return api.get("/api/v1/reports/withholding-summary?walletId=" + merchant.id() + "&year=" + year)
                .expect(200)
                .json();
    }
}
