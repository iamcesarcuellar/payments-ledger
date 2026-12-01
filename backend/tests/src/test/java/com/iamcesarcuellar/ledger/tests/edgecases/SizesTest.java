package com.iamcesarcuellar.ledger.tests.edgecases;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Footprint;
import com.iamcesarcuellar.ledger.testing.Invariants;
import com.iamcesarcuellar.ledger.testing.Jobs;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * Sizes at their edges (ADR 25, 18): the largest amount of a line and one more; the largest turnover of an account, which
 * may go negative or not; long texts and texts outside ASCII, with a character PostgreSQL cannot keep; the empty page,
 * the last page, and a cursor followed while newer rows arrive.
 */
@Tag("edge-cases")
class SizesTest {

    private static final long LARGEST = 999_999_999_999_999L;
    private static final long TURNOVER = 9_007_199_254_740_991L;

    @Test
    void theLargestAmountIsTakenAndOneMoreIsRefused() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID bank = organization.account("payout_bank");
        UUID capital = organization.account("capital");
        api.post("/api/v1/entries", TestOrg.entryBody("The largest", bank, capital, LARGEST), Keys.fresh())
                .expect(201);
        Footprint before = Footprint.of(organization.id);
        Api.Reply refused =
                api.post("/api/v1/entries", TestOrg.entryBody("One more", bank, capital, LARGEST + 1), Keys.fresh());
        assertThat(refused.status()).as(refused.text()).isEqualTo(422);
        assertThat(refused.problem()).isEqualTo("amount-out-of-range");
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        Invariants.hold(organization.id);
    }

    @Test
    void aWalletsTurnoverStopsAtItsLimitAndAnEntryBeyondItIsRefused() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        UUID bank = organization.account("payout_bank");
        long credited = 0;
        while (TURNOVER - credited >= LARGEST) {
            api.post(
                            "/api/v1/entries",
                            TestOrg.entryBody("Up to the limit", bank, wallet.accountId(), LARGEST),
                            Keys.fresh())
                    .expect(201);
            credited += LARGEST;
        }
        api.post(
                        "/api/v1/entries",
                        TestOrg.entryBody("To the limit", bank, wallet.accountId(), TURNOVER - credited),
                        Keys.fresh())
                .expect(201);
        Footprint before = Footprint.of(organization.id);
        Api.Reply beyond = api.post(
                "/api/v1/entries", TestOrg.entryBody("Beyond the limit", bank, wallet.accountId(), 1), Keys.fresh());
        assertThat(beyond.status()).as(beyond.text()).isEqualTo(422);
        assertThat(beyond.problem()).isEqualTo("amount-out-of-range");
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        assertThat(api.get("/api/v1/accounts/" + wallet.accountId()).expect(200).number("/balance/credits"))
                .isEqualTo(TURNOVER);
        Invariants.hold(organization.id);
    }

    /**
     * An account moved by deltas (capital, which may go negative) while the folder runs, as it does every second: the
     * entry that would take its credits past the limit is refused and names it, and one that ends exactly at the limit
     * is taken. The debits are spread over five accounts, so that only capital comes near its limit.
     */
    @Test
    void anAccountMovedByDeltasIsRefusedAtItsTurnoverLimitWhileTheFolderRuns() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID capital = organization.account("capital");
        List<UUID> debited = debitAccounts(organization);
        for (int index = 0; index < 9; index++) {
            api.post(
                            "/api/v1/entries",
                            TestOrg.entryBody("Toward the limit", debited.get(index % 5), capital, LARGEST),
                            Keys.fresh())
                    .expect(201);
            Jobs.foldBalances();
        }
        Footprint before = Footprint.of(organization.id);
        Api.Reply past = api.post(
                "/api/v1/entries", TestOrg.entryBody("Past the limit", debited.get(4), capital, LARGEST), Keys.fresh());
        assertThat(past.status()).as(past.text()).isEqualTo(422);
        assertThat(past.problem()).isEqualTo("amount-out-of-range");
        assertThat(past.string("/accountId")).isEqualTo(capital.toString());
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        long room = TURNOVER - 9 * LARGEST;
        api.post("/api/v1/entries", TestOrg.entryBody("To the limit", debited.get(4), capital, room), Keys.fresh())
                .expect(201);
        Api.Reply one =
                api.post("/api/v1/entries", TestOrg.entryBody("One more", debited.get(0), capital, 1), Keys.fresh());
        assertThat(one.status())
                .as("one more, with the last delta still pending → " + one.text())
                .isEqualTo(422);
        Jobs.foldBalances();
        assertThat(api.get("/api/v1/accounts/" + capital).expect(200).number("/balance/credits"))
                .isEqualTo(TURNOVER);
        Invariants.hold(organization.id);
    }

    /**
     * Entries that arrived while nothing folded (the database adds up the pending deltas only past half the range) can
     * take an account past its limit. The folder then stops the folding of that account alone, keeps its deltas pending
     * (reads still add them up), folds every other account, and the account takes no more entries.
     */
    @Test
    void entriesThatPassedTheLimitWhileNothingFoldedStopThatAccountAloneAndTheOthersFold() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID capital = organization.account("capital");
        List<UUID> debited = debitAccounts(organization);
        TestOrg.Wallet wallet = organization.wallet("customer");
        for (int index = 0; index < 10; index++) {
            api.post(
                            "/api/v1/entries",
                            TestOrg.entryBody("While nothing folds", debited.get(index % 5), capital, LARGEST),
                            Keys.fresh())
                    .expect(201);
        }
        organization.fund(wallet, 1_000);
        Jobs.foldBalances();
        var jdbc = TestApplication.jdbc();
        assertThat(jdbc.sql("SELECT folding_stopped_at IS NOT NULL FROM ledger.balances WHERE account_id = :a")
                        .param("a", capital)
                        .query(Boolean.class)
                        .single())
                .as("capital's folding stopped")
                .isTrue();
        assertThat(jdbc.sql("""
                        SELECT count(*) FROM ledger.balance_deltas d JOIN ledger.balances b ON b.account_id = d.account_id
                        WHERE b.organization_id = :org AND d.account_id <> :capital""")
                        .param("org", organization.id)
                        .param("capital", capital)
                        .query(Long.class)
                        .single())
                .as("every other account folded")
                .isZero();
        assertThat(api.get("/api/v1/accounts/" + capital).expect(200).number("/balance/credits"))
                .as("reads still add the pending deltas up")
                .isEqualTo(10 * LARGEST);
        Api.Reply more = api.post(
                "/api/v1/entries", TestOrg.entryBody("After it stopped", debited.get(0), capital, 1), Keys.fresh());
        assertThat(more.status()).as(more.text()).isEqualTo(422);
        assertThat(more.string("/accountId")).isEqualTo(capital.toString());
        organization.fund(wallet, 1_000);
        Jobs.foldBalances();
        assertThat(api.get("/api/v1/accounts/" + wallet.accountId()).expect(200).number("/balance/balance"))
                .isEqualTo(2_000);
        Invariants.hold(organization.id);
    }

    private static List<UUID> debitAccounts(TestOrg organization) {
        return List.of(
                organization.account("rail_costs"),
                organization.account("bank_costs"),
                organization.account("reconciliation_adjustments"),
                organization.account("rail_clearing"),
                organization.account("payout_bank"));
    }

    @Test
    void longTextsAndTextsOutsideAsciiAreKeptAsTheyAreAndTooLongOrNulOnesAreRefused() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID bank = organization.account("payout_bank");
        UUID capital = organization.account("capital");
        String accents = "ñ".repeat(200);
        Api.Reply kept = api.post("/api/v1/entries", TestOrg.entryBody(accents, bank, capital, 1), Keys.fresh())
                .expect(201);
        assertThat(api.get("/api/v1/entries/" + kept.id()).expect(200).string("/description"))
                .isEqualTo(accents);
        Api.Reply tooLong =
                api.post("/api/v1/entries", TestOrg.entryBody("ñ".repeat(201), bank, capital, 1), Keys.fresh());
        assertThat(tooLong.status()).as(tooLong.text()).isEqualTo(400);
        String mixed = "Café Muñoz & \"Peña\" <Ölçer> 日本 🙂";
        Api.Reply wallet = api.post(
                        "/api/v1/wallets",
                        Map.of(
                                "holder",
                                Map.of("kind", "merchant", "externalReference", "UNICODE-1", "name", mixed),
                                "currency",
                                "COP"))
                .expect(201);
        assertThat(wallet.string("/holder/name")).isEqualTo(mixed);
        Footprint before = Footprint.of(organization.id);
        Api.Reply nul =
                api.post("/api/v1/entries", TestOrg.entryBody("before\u0000after", bank, capital, 1), Keys.fresh());
        assertThat(nul.status())
                .as("a text PostgreSQL cannot keep → " + nul.text())
                .isEqualTo(400);
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
    }

    @Test
    void theEmptyPageTheLastPageAndACursorWhileNewerEntriesArrive() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        JsonNode empty = api.get("/api/v1/entries?limit=5").expect(200).json();
        assertThat(empty.get("items")).isEmpty();
        assertThat(empty.path("nextCursor").isNull() || empty.path("nextCursor").isMissingNode())
                .isTrue();
        UUID bank = organization.account("payout_bank");
        UUID capital = organization.account("capital");
        List<UUID> older = new ArrayList<>();
        for (int index = 0; index < 5; index++) {
            older.add(organization.entry(bank, capital, 100 + index));
        }
        JsonNode first = api.get("/api/v1/entries?limit=2").expect(200).json();
        Set<String> seen = new HashSet<>();
        first.get("items").forEach(item -> seen.add(item.get("id").asString()));
        for (int index = 0; index < 3; index++) {
            organization.entry(bank, capital, 900 + index);
        }
        String cursor = first.get("nextCursor").asString();
        int pages = 1;
        while (cursor != null) {
            JsonNode page = api.get("/api/v1/entries?limit=2&cursor="
                            + java.net.URLEncoder.encode(cursor, java.nio.charset.StandardCharsets.UTF_8))
                    .expect(200)
                    .json();
            for (JsonNode item : page.get("items")) {
                assertThat(seen.add(item.get("id").asString()))
                        .as("no entry twice across pages")
                        .isTrue();
            }
            JsonNode next = page.path("nextCursor");
            cursor = next.isNull() || next.isMissingNode() ? null : next.asString();
            pages++;
            assertThat(pages).as("the pages end").isLessThan(10);
        }
        assertThat(seen)
                .as("the five entries before the first page, none newer, none missed")
                .containsExactlyInAnyOrderElementsOf(
                        older.stream().map(UUID::toString).toList());
    }
}
