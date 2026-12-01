package com.iamcesarcuellar.ledger.tests.properties;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Invariants;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.Property;
import com.iamcesarcuellar.ledger.testing.Scenario;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestEvents;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * The reports (ADR 104, 105, 110), for any ledger and any period: the trial balance's three equalities hold; the
 * closing balance of a period is the opening one of the next; splitting a period in two changes nothing; an account's
 * statement ties with the ledger's lines and its CSV is the same every time it is read; and a merchant's settlement ties
 * with the wallet's balance.
 */
@Tag("properties")
class ReportsPropertyTest {

    /** A ledger to build: entries between accounts at moments apart, a few payments, and where to cut the period. */
    record Ledger(List<long[]> entries, List<Long> payments, double from, double split, double to) {
        @Override
        public String toString() {
            return entries.size() + " entries "
                    + entries.stream()
                            .map(entry -> entry[0] + "→" + entry[1] + ":" + entry[2] + "+" + entry[3] + "s")
                            .toList()
                    + ", payments " + payments + ", period at " + from + "/" + split + "/"
                    + to + " of the ledger's time";
        }
    }

    @Test
    void theTrialBalanceStatementsAndSettlementTieForAnyLedgerAndAnyPeriod() {
        Property.of("reports of a ledger", ReportsPropertyTest::ledger)
                .cases(5, 30)
                .check(ReportsPropertyTest::run);
    }

    private static Ledger ledger(SplittableRandom random) {
        List<long[]> entries = new ArrayList<>();
        int count = 8 + random.nextInt(14);
        for (int index = 0; index < count; index++) {
            entries.add(new long[] {
                random.nextInt(5),
                random.nextInt(5),
                Property.between(random, 1L, 900_000L),
                Property.pick(random, List.of(1L, 7L, 60L, 900L, 3600L, 10_800L))
            });
        }
        List<Long> payments = new ArrayList<>();
        for (int index = random.nextInt(4); index > 0; index--) {
            payments.add(Property.between(random, 1L, 3_000_000L));
        }
        double a = random.nextDouble(-0.2, 1.1);
        double b = random.nextDouble(-0.2, 1.1);
        double low = Math.min(a, b);
        double high = Math.max(a, b) + 0.01;
        return new Ledger(entries, payments, low, low + (high - low) * random.nextDouble(0.05, 0.95), high);
    }

    private static void run(Ledger ledger) {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet merchant = organization.wallet("merchant");
        List<UUID> accounts = List.of(
                organization.account("payout_bank"),
                organization.account("capital"),
                organization.wallet("customer").accountId(),
                organization.wallet("customer").accountId(),
                merchant.accountId());
        Map<String, Object> fee = new HashMap<>();
        fee.put("rate", 1500);
        fee.put("fixedAmount", 20_000);
        api.post("/api/v1/pricing/fee", fee, Keys.fresh()).expect(201);
        String key = Scenario.mobileKey(api, merchant);
        Instant start = TestApplication.CLOCK.instant().truncatedTo(ChronoUnit.MILLIS);
        long[] balances = new long[accounts.size()];
        for (long[] entry : ledger.entries()) {
            int debit = (int) entry[0];
            int credit = (int) entry[1] == debit ? (debit + 1) % accounts.size() : (int) entry[1];
            // The wallets (2 to 4) may not go negative: an entry that would overdraw one is funded first from the bank.
            if (debit >= 2 && balances[debit] < entry[2]) {
                organization.entry(accounts.getFirst(), accounts.get(debit), entry[2]);
                balances[debit] += entry[2];
            }
            organization.entry(accounts.get(debit), accounts.get(credit), entry[2]);
            if (debit >= 2) {
                balances[debit] -= entry[2];
            }
            if (credit >= 2) {
                balances[credit] += entry[2];
            }
            TestApplication.CLOCK.advance(Duration.ofSeconds(entry[3]));
        }
        for (long amount : ledger.payments()) {
            Scenario.pay(api, key, amount);
            TestApplication.CLOCK.advance(Duration.ofSeconds(30));
        }
        Instant end = TestApplication.CLOCK.instant().truncatedTo(ChronoUnit.MILLIS);
        TestApplication.CLOCK.advance(Duration.ofSeconds(10));
        TestEvents.publish();
        long span = Duration.between(start, end).toMillis();
        Instant from = start.plusMillis((long) (span * ledger.from()));
        Instant split = start.plusMillis((long) (span * ledger.split()));
        Instant to = start.plusMillis((long) (span * ledger.to()));
        if (!to.isAfter(split)) {
            to = split.plusMillis(1);
        }
        if (!split.isAfter(from)) {
            split = from.plusMillis(1);
            to = to.isAfter(split) ? to : split.plusMillis(1);
        }
        if (to.isAfter(TestApplication.CLOCK.instant().minusSeconds(6))) {
            to = TestApplication.CLOCK.instant().minusSeconds(6);
            split = split.isBefore(to) ? split : to.minusMillis(1);
            from = from.isBefore(split) ? from : split.minusMillis(1);
        }

        JsonNode whole = trialBalance(api, from, to);
        JsonNode first = trialBalance(api, from, split);
        JsonNode second = trialBalance(api, split, to);
        for (JsonNode report : List.of(whole, first, second)) {
            assertThat(report.get("balanced").asBoolean())
                    .as("balanced: " + report.get("checks"))
                    .isTrue();
            report.get("checks")
                    .forEach(check -> assertThat(check.get("holds").asBoolean())
                            .as(check.toString())
                            .isTrue());
        }
        Map<String, JsonNode> wholeRows = rows(whole);
        Map<String, JsonNode> firstRows = rows(first);
        Map<String, JsonNode> secondRows = rows(second);
        for (Map.Entry<String, JsonNode> row : wholeRows.entrySet()) {
            JsonNode a = firstRows.get(row.getKey());
            JsonNode b = secondRows.get(row.getKey());
            assertThat(a).as("the first half has the row " + row.getKey()).isNotNull();
            assertThat(b).as("the second half has the row " + row.getKey()).isNotNull();
            String account = "account " + row.getKey();
            assertThat(a.get("closingBalance").asLong())
                    .as(account + ": the first half closes where the second opens")
                    .isEqualTo(b.get("openingBalance").asLong());
            assertThat(row.getValue().get("openingBalance").asLong())
                    .as(account + ": opening")
                    .isEqualTo(a.get("openingBalance").asLong());
            assertThat(row.getValue().get("closingBalance").asLong())
                    .as(account + ": closing")
                    .isEqualTo(b.get("closingBalance").asLong());
            assertThat(row.getValue().get("debits").asLong())
                    .as(account + ": debits")
                    .isEqualTo(a.get("debits").asLong() + b.get("debits").asLong());
            assertThat(row.getValue().get("credits").asLong())
                    .as(account + ": credits")
                    .isEqualTo(a.get("credits").asLong() + b.get("credits").asLong());
        }

        for (UUID account : List.of(accounts.getFirst(), accounts.get(2), merchant.accountId())) {
            JsonNode statement = statement(api, account, from, to);
            assertThat(statement.at("/check/holds").asBoolean())
                    .as("the statement's equality " + statement.get("check"))
                    .isTrue();
            assertThat(statement.at("/coverage/complete").asBoolean())
                    .as("coverage " + statement.get("coverage"))
                    .isTrue();
            long lines = TestApplication.jdbc()
                    .sql("""
                            SELECT count(*) FROM ledger.entry_lines l JOIN ledger.entries e ON e.id = l.entry_id
                            WHERE l.account_id = :account AND e.recorded_at >= :from AND e.recorded_at < :to""")
                    .param("account", account)
                    .param("from", java.sql.Timestamp.from(from))
                    .param("to", java.sql.Timestamp.from(to))
                    .query(Long.class)
                    .single();
            assertThat(statement.get("movements").asLong())
                    .as("the statement's movements are the ledger's lines")
                    .isEqualTo(lines);
            JsonNode row = wholeRows.get(account.toString());
            if (row != null) {
                assertThat(statement.get("closingBalance").asLong())
                        .as("the statement closes as the trial balance")
                        .isEqualTo(row.get("closingBalance").asLong());
                assertThat(statement.get("openingBalance").asLong())
                        .isEqualTo(row.get("openingBalance").asLong());
            }
            JsonNode before = statement(api, account, from, split);
            JsonNode after = statement(api, account, split, to);
            assertThat(before.get("closingBalance").asLong())
                    .as("a statement closes where the next opens")
                    .isEqualTo(after.get("openingBalance").asLong());
            String path = "/api/v1/reports/statement.csv?accountId=" + account + "&from=" + from + "&to=" + to;
            byte[] csv = api.get(path).expect(200).bytes();
            assertThat(api.get(path).expect(200).bytes())
                    .as("the CSV is the same every time")
                    .isEqualTo(csv);
        }

        JsonNode settlement = api.get(
                        "/api/v1/reports/merchant-settlement?walletId=" + merchant.id() + "&from=" + from + "&to=" + to)
                .expect(200)
                .json();
        assertThat(settlement.get("balanced").asBoolean())
                .as("the settlement " + settlement.get("checks"))
                .isTrue();
        assertThat(settlement.get("computedClosing").asLong())
                .isEqualTo(settlement.get("closingBalance").asLong());
        JsonNode merchantRow = wholeRows.get(merchant.accountId().toString());
        if (merchantRow != null) {
            assertThat(settlement.get("closingBalance").asLong())
                    .as("the settlement closes at the wallet's balance")
                    .isEqualTo(merchantRow.get("closingBalance").asLong());
        }
        Invariants.hold(organization.id);
    }

    private static JsonNode trialBalance(Api api, Instant from, Instant to) {
        return api.get("/api/v1/reports/trial-balance?currency=COP&from=" + from + "&to=" + to)
                .expect(200)
                .json();
    }

    private static JsonNode statement(Api api, UUID account, Instant from, Instant to) {
        return api.get("/api/v1/reports/statement?accountId=" + account + "&from=" + from + "&to=" + to + "&limit=200")
                .expect(200)
                .json();
    }

    private static Map<String, JsonNode> rows(JsonNode report) {
        Map<String, JsonNode> rows = new HashMap<>();
        report.get("rows").forEach(row -> {
            if ("posting".equals(row.get("kind").asString())) {
                rows.put(row.get("accountId").asString(), row);
            }
        });
        return rows;
    }
}
