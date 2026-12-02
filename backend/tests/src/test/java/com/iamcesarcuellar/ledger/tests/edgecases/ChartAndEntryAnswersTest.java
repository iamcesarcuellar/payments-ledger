package com.iamcesarcuellar.ledger.tests.edgecases;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Footprint;
import com.iamcesarcuellar.ledger.testing.Invariants;
import com.iamcesarcuellar.ledger.testing.Jobs;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * What the chart of accounts, the wallets and the entries answer through the API, one behaviour per
 * test: custom accounts created, renamed, closed and reopened, and every refusal of the chart (its
 * parent, its code, its currency, the accounts it never changes, the money closing would hide);
 * balances and the totals of groups; wallets closed and reopened, a holder's kind, a wallet's
 * currency, the list's parameters and its search with accents; an entry's lines, accounts and
 * amounts, a decimal amount, the key's shape, an entry that is not there, and the list's filters,
 * pages and parameters; the optional key of the other writes, the fingerprint of the canonical JSON,
 * and a key's lifetime with the purge that deletes it.
 */
@Tag("edge-cases")
class ChartAndEntryAnswersTest {

    private static final long LARGEST = 999_999_999_999_999L;

    @AfterEach
    void resumeTheClock() {
        TestApplication.CLOCK.resume();
    }

    // The chart of accounts

    @Test
    void aCustomGroupAndAPostingAccountInsideItAreCreatedWithTheirParentsType() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID expenses = group(api, "expenses");
        Api.Reply costs = createAccount(api, expenses, "5000.synth", "Synthetic costs", "group", null, null)
                .expect(201);
        assertThat(costs.headers().firstValue("Location").orElse("")).endsWith("/api/v1/accounts/" + costs.id());
        assertThat(costs.string("/code")).as("a code is kept in capitals").isEqualTo("5000.SYNTH");
        assertThat(costs.string("/kind")).isEqualTo("group");
        assertThat(costs.string("/type")).as("a child has its parent's type").isEqualTo("expense");
        assertThat(costs.string("/normalSide")).isEqualTo("debit");
        assertThat(costs.string("/origin")).isEqualTo("custom");
        assertThat(costs.string("/purpose"))
                .as("only system accounts have a purpose")
                .isNull();
        assertThat(costs.string("/currency")).as("a group has no currency").isNull();
        assertThat(costs.string("/balanceConstraint")).isEqualTo("none");
        assertThat(costs.string("/parentId")).isEqualTo(expenses.toString());
        assertThat(costs.string("/status")).isEqualTo("active");
        assertThat(costs.at("/totals"))
                .as("a group with nothing inside it holds nothing")
                .isEmpty();
        Api.Reply travel = createAccount(
                        api, costs.id(), "5000.SYNTH.TRAVEL", "  Synthetic travel  ", "posting", "cop", "non_negative")
                .expect(201);
        assertThat(travel.string("/name"))
                .as("the name without its outer spaces")
                .isEqualTo("Synthetic travel");
        assertThat(travel.string("/kind")).isEqualTo("posting");
        assertThat(travel.string("/type")).isEqualTo("expense");
        assertThat(travel.string("/currency")).as("the currency in capitals").isEqualTo("COP");
        assertThat(travel.string("/balanceConstraint")).isEqualTo("non_negative");
        assertThat(travel.string("/parentId")).isEqualTo(costs.id().toString());
        assertThat(travel.number("/balance/balance")).isZero();
        assertThat(travel.number("/balance/available")).isZero();
        JsonNode chart = chart(api);
        assertThat(text(item(chart, costs.id()), "code")).isEqualTo("5000.SYNTH");
        assertThat(text(item(chart, travel.id()), "parentId"))
                .isEqualTo(costs.id().toString());
        assertThat(api.get("/api/v1/accounts/" + travel.id()).expect(200).string("/code"))
                .isEqualTo("5000.SYNTH.TRAVEL");
    }

    @Test
    void aCustomAccountIsRenamedAndClosingOrReopeningItASecondTimeChangesNothing() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID expenses = group(api, "expenses");
        UUID travel = createAccount(api, expenses, "5000.TRAVEL", "Synthetic travel", "posting", "COP", null)
                .expect(201)
                .id();
        String path = "/api/v1/accounts/" + travel;
        Api.Reply renamed =
                api.patch(path, Map.of("name", "  Synthetic trips  ")).expect(200);
        assertThat(renamed.string("/name"))
                .as("the name without its outer spaces")
                .isEqualTo("Synthetic trips");
        assertThat(renamed.string("/code")).as("the code stays as it was").isEqualTo("5000.TRAVEL");
        Api.Reply closed = api.post(path + "/close", null).expect(200);
        assertThat(closed.string("/status")).isEqualTo("closed");
        assertThat(closed.string("/closedAt")).isNotNull();
        Api.Reply closedAgain = api.post(path + "/close", null).expect(200);
        assertThat(closedAgain.string("/status")).isEqualTo("closed");
        assertThat(closedAgain.string("/closedAt"))
                .as("closing it again changes nothing")
                .isEqualTo(closed.string("/closedAt"));
        Api.Reply reopened = api.post(path + "/reopen", null).expect(200);
        assertThat(reopened.string("/status")).isEqualTo("active");
        assertThat(reopened.string("/closedAt")).isNull();
        Api.Reply reopenedAgain = api.post(path + "/reopen", null).expect(200);
        assertThat(reopenedAgain.string("/status"))
                .as("reopening it again changes nothing")
                .isEqualTo("active");
        assertThat(api.get(path).expect(200).string("/name")).isEqualTo("Synthetic trips");
    }

    /**
     * A group closes only once every account inside it is closed; while it is closed nothing is
     * created inside it and nothing inside it reopens, until the group reopens itself.
     */
    @Test
    void aGroupClosesAfterTheAccountsInsideItAndNothingOpensInsideItWhileItIsClosed() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID expenses = group(api, "expenses");
        UUID costs = createAccount(api, expenses, "5000.SYNTH", "Synthetic costs", "group", null, null)
                .expect(201)
                .id();
        UUID child = createAccount(api, costs, "5000.SYNTH.A1", "Synthetic child", "posting", "COP", null)
                .expect(201)
                .id();
        Footprint before = Footprint.of(organization.id);
        refusal(api.post("/api/v1/accounts/" + costs + "/close", null), 409, "account-has-active-children");
        assertThat(status(api, costs)).isEqualTo("active");
        api.post("/api/v1/accounts/" + child + "/close", null).expect(200);
        assertThat(api.post("/api/v1/accounts/" + costs + "/close", null)
                        .expect(200)
                        .string("/status"))
                .as("once the account inside it is closed")
                .isEqualTo("closed");
        long chart = accounts(organization.id);
        refusal(
                createAccount(api, costs, "5000.SYNTH.A2", "Synthetic second child", "posting", "COP", null),
                409,
                "parent-account-closed");
        assertThat(accounts(organization.id)).as("nothing was created").isEqualTo(chart);
        refusal(api.post("/api/v1/accounts/" + child + "/reopen", null), 409, "parent-account-closed");
        assertThat(status(api, child)).isEqualTo("closed");
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        api.post("/api/v1/accounts/" + costs + "/reopen", null).expect(200);
        assertThat(api.post("/api/v1/accounts/" + child + "/reopen", null)
                        .expect(200)
                        .string("/status"))
                .as("once its group is open again")
                .isEqualTo("active");
    }

    @Test
    void aNewAccountsParentIsAGroupOfTheOrganizationOutsideTheWalletGroups() {
        TestOrg organization = TestOrg.create();
        TestOrg other = TestOrg.create();
        Api api = organization.api();
        UUID capital = organization.account("capital");
        UUID customerWallets = group(api, "customer_wallets");
        UUID merchantWallets = group(api, "merchant_wallets");
        UUID foreign = group(other.api(), "expenses");
        Footprint before = Footprint.of(organization.id);
        long chart = accounts(organization.id);
        refusal(
                createAccount(api, UUID.randomUUID(), "5000.NOWHERE", "Synthetic", "posting", "COP", null),
                422,
                "parent-account-not-found");
        refusal(
                createAccount(api, foreign, "5000.ELSEWHERE", "Synthetic", "posting", "COP", null),
                422,
                "parent-account-not-found");
        refusal(
                createAccount(api, capital, "3100.INSIDE", "Synthetic", "posting", "COP", null),
                422,
                "parent-not-a-group");
        refusal(
                createAccount(api, customerWallets, "2100.EXTRA", "Synthetic", "posting", "COP", null),
                422,
                "parent-reserved-for-wallets");
        refusal(
                createAccount(api, merchantWallets, "2200.EXTRA", "Synthetic", "group", null, null),
                422,
                "parent-reserved-for-wallets");
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        assertThat(accounts(organization.id))
                .as("nothing was added to the chart")
                .isEqualTo(chart);
    }

    /**
     * A custom account's code is its parent's code, a dot and 1 to 12 letters or digits (the field
     * error ParentPrefix otherwise), kept in capitals, and no other account of the organization has
     * it, whatever its case.
     */
    @Test
    void aCodeIsItsParentsCodeADotAndOneSegmentAndNoOtherAccountOfTheOrganizationHasIt() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID expenses = group(api, "expenses");
        long chart = accounts(organization.id);
        List<String> malformed = List.of("4000.TRAVEL", "5000TRAVEL", "5000.", "5000.TRAVEL-1", "5000.ABCDEFGHIJKLM");
        for (String code : malformed) {
            fieldError(
                    createAccount(api, expenses, code, "Synthetic travel", "posting", "COP", null),
                    "#/code",
                    "ParentPrefix");
        }
        assertThat(accounts(organization.id))
                .as("nothing was added to the chart")
                .isEqualTo(chart);
        createAccount(api, expenses, "5000.ABCDEFGHIJKL", "Synthetic longest segment", "posting", "COP", null)
                .expect(201);
        createAccount(api, expenses, "5000.TRAVEL", "Synthetic travel", "posting", "COP", null)
                .expect(201);
        long created = accounts(organization.id);
        refusal(
                createAccount(api, expenses, "5000.travel", "Synthetic trips", "posting", "COP", null),
                409,
                "account-code-taken");
        assertThat(accounts(organization.id)).isEqualTo(created);
    }

    @Test
    void aPostingAccountNeedsASupportedCurrencyAndAGroupHasNeitherACurrencyNorABalanceConstraint() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID expenses = group(api, "expenses");
        List<String> currencies = new ArrayList<>();
        for (JsonNode currency : api.get("/api/v1/currencies").expect(200).at("/items")) {
            currencies.add(text(currency, "code"));
        }
        assertThat(currencies)
                .as("the currency this test asks for is none of them")
                .contains("COP", "USD")
                .doesNotContain("XTS");
        Footprint before = Footprint.of(organization.id);
        long chart = accounts(organization.id);
        fieldError(
                createAccount(api, expenses, "5000.NOCUR", "Synthetic", "posting", null, null),
                "#/currency",
                "NotNull");
        fieldError(
                createAccount(api, expenses, "5000.GRPCUR", "Synthetic", "group", "COP", null), "#/currency", "Null");
        fieldError(
                createAccount(api, expenses, "5000.GRPNN", "Synthetic", "group", null, "non_negative"),
                "#/balanceConstraint",
                "Null");
        refusal(
                createAccount(api, expenses, "5000.TESTCUR", "Synthetic", "posting", "XTS", null),
                422,
                "currency-not-supported");
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        assertThat(accounts(organization.id))
                .as("nothing was added to the chart")
                .isEqualTo(chart);
    }

    @Test
    void systemAccountsAndWalletAccountsAreNeitherRenamedNorClosedNorReopenedThroughTheChart() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID capital = organization.account("capital");
        UUID expenses = group(api, "expenses");
        TestOrg.Wallet wallet = organization.wallet("merchant");
        Footprint before = Footprint.of(organization.id);
        for (UUID system : List.of(capital, expenses)) {
            for (Api.Reply reply : changes(api, system)) {
                refusal(reply, 409, "system-account-locked");
            }
        }
        for (Api.Reply reply : changes(api, wallet.accountId())) {
            refusal(reply, 409, "wallet-account-locked");
            assertThat(reply.string("/walletId"))
                    .as("the wallet it changes through")
                    .isEqualTo(wallet.id().toString());
        }
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        Api.Reply capitalNow = api.get("/api/v1/accounts/" + capital).expect(200);
        assertThat(capitalNow.string("/name")).isEqualTo("Capital");
        assertThat(capitalNow.string("/status")).isEqualTo("active");
        Api.Reply walletAccount =
                api.get("/api/v1/accounts/" + wallet.accountId()).expect(200);
        assertThat(walletAccount.string("/origin")).isEqualTo("wallet");
        assertThat(walletAccount.string("/name"))
                .as("its holder's name")
                .isEqualTo("Synthetic holder " + wallet.reference());
        assertThat(walletAccount.string("/status")).isEqualTo("active");
    }

    /**
     * A posting account that never moved closes at once; one with a balance is refused, naming what
     * it holds, and nothing changes; once an entry takes its balance to zero it closes, whatever it
     * moved before, and then takes no entry.
     */
    @Test
    void aCustomPostingAccountClosesOnlyAtAZeroBalanceAndThenTakesNoEntry() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID expenses = group(api, "expenses");
        UUID capital = organization.account("capital");
        UUID unused = createAccount(api, expenses, "5000.UNUSED", "Synthetic unused", "posting", "COP", null)
                .expect(201)
                .id();
        assertThat(api.post("/api/v1/accounts/" + unused + "/close", null)
                        .expect(200)
                        .string("/status"))
                .as("an account that never moved closes at once")
                .isEqualTo("closed");
        UUID travel = createAccount(api, expenses, "5000.TRAVEL", "Synthetic travel", "posting", "COP", null)
                .expect(201)
                .id();
        String close = "/api/v1/accounts/" + travel + "/close";
        organization.entry(travel, capital, 2_500);
        Footprint before = Footprint.of(organization.id);
        Api.Reply holding = refusal(api.post(close, null), 409, "account-has-balance");
        assertThat(holding.string("/accountId")).isEqualTo(travel.toString());
        assertThat(holding.string("/currency")).isEqualTo("COP");
        assertThat(holding.number("/balance")).isEqualTo(2_500);
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        assertThat(status(api, travel)).isEqualTo("active");
        organization.entry(capital, travel, 2_500);
        Api.Reply closed = api.post(close, null).expect(200);
        assertThat(closed.string("/status"))
                .as("at a zero balance, whatever it moved before")
                .isEqualTo("closed");
        assertThat(closed.number("/balance/debits")).isEqualTo(2_500);
        assertThat(closed.number("/balance/credits")).isEqualTo(2_500);
        Footprint whileClosed = Footprint.of(organization.id);
        Api.Reply posted = refusal(
                record(api, TestOrg.entryBody("To a closed account", travel, capital, 100)), 422, "account-closed");
        assertThat(posted.string("/accountId")).isEqualTo(travel.toString());
        assertThat(Footprint.of(organization.id)).isEqualTo(whileClosed);
        Invariants.hold(organization.id);
    }

    /**
     * Balances in the chart: each posting account shows its debits, credits, balance, held and
     * available amounts, and each group what the accounts and the groups inside it hold, currency by
     * currency, on its normal side, wallets and what their holds set aside included; a caller who may
     * not see entries gets neither.
     */
    @Test
    void theChartShowsEachPostingAccountsBalanceAndEachGroupsTotalsRolledUpPerCurrency() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID expenses = group(api, "expenses");
        UUID costs = createAccount(api, expenses, "5000.SYNTH", "Synthetic costs", "group", null, null)
                .expect(201)
                .id();
        UUID travel = createAccount(api, costs, "5000.SYNTH.TRAVEL", "Synthetic travel", "posting", "COP", null)
                .expect(201)
                .id();
        UUID capital = organization.account("capital");
        UUID bankInDollars = systemAccount(api, "payout_bank", "USD");
        UUID costsInDollars = systemAccount(api, "bank_costs", "USD");
        TestOrg.Wallet wallet = organization.wallet("customer");
        organization.entry(travel, capital, 2_500);
        record(
                        api,
                        entry(
                                "Synthetic costs in dollars",
                                List.of(
                                        line(costsInDollars, "debit", 700, "USD"),
                                        line(bankInDollars, "credit", 700, "USD"))))
                .expect(201);
        organization.fund(wallet, 10_000);
        api.post(
                        "/api/v1/holds",
                        Map.of(
                                "accountId",
                                wallet.accountId(),
                                "amount",
                                3_000,
                                "currency",
                                "COP",
                                "description",
                                "Synthetic hold",
                                "expiresIn",
                                3600),
                        Keys.fresh())
                .expect(201);
        JsonNode chart = chart(api);
        JsonNode balance = item(chart, travel).path("balance");
        assertThat(balance.path("debits").asLong()).isEqualTo(2_500);
        assertThat(balance.path("credits").asLong()).isZero();
        assertThat(balance.path("balance").asLong()).isEqualTo(2_500);
        assertThat(balance.path("held").asLong()).isZero();
        assertThat(balance.path("available").asLong()).isEqualTo(2_500);
        assertThat(totals(item(chart, costs))).containsExactly("COP 2500 held 0 available 2500");
        assertThat(totals(item(chart, expenses)))
                .as("its own accounts and the group inside it")
                .containsExactly("COP 2500 held 0 available 2500", "USD 700 held 0 available 700");
        assertThat(totals(item(chart, groupIn(chart, "customer_wallets"))))
                .as("wallets, with what is held")
                .containsExactly("COP 10000 held 3000 available 7000");
        assertThat(totals(item(chart, groupIn(chart, "merchant_wallets"))))
                .as("a group with no account")
                .isEmpty();
        assertThat(totals(item(chart, groupIn(chart, "liabilities"))))
                .as("its accounts and its two wallet groups")
                .containsExactly("COP 10000 held 3000 available 7000", "USD 0 held 0 available 0");
        assertThat(totals(item(chart, groupIn(chart, "assets"))))
                .as("on its normal side: a credit lowers it")
                .containsExactly("COP 10000 held 0 available 10000", "USD -700 held 0 available -700");
        assertThat(totals(item(chart, groupIn(chart, "equity")))).containsExactly("COP 2500 held 0 available 2500");
        assertThat(chart)
                .as("wallet accounts are listed under /wallets, not in the chart")
                .noneMatch(account -> wallet.accountId().toString().equals(text(account, "id")));
        JsonNode blind = organization
                .token(List.of("accounts.view"))
                .get("/api/v1/accounts")
                .expect(200)
                .at("/items");
        assertThat(absent(item(blind, travel).path("balance")))
                .as("no balance without entries.view")
                .isTrue();
        assertThat(absent(item(blind, expenses).path("totals")))
                .as("no totals without entries.view")
                .isTrue();
        Invariants.hold(organization.id);
    }

    // Wallets

    @Test
    void aWalletClosesOnlyAtAZeroBalanceTakesNoEntryWhileClosedAndReopens() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID bank = organization.account("payout_bank");
        TestOrg.Wallet wallet = organization.wallet("customer");
        String path = "/api/v1/wallets/" + wallet.id();
        organization.fund(wallet, 3_000);
        Footprint before = Footprint.of(organization.id);
        Api.Reply withMoney = refusal(api.post(path + "/close", null), 409, "account-has-balance");
        assertThat(withMoney.string("/accountId")).isEqualTo(wallet.accountId().toString());
        assertThat(withMoney.string("/currency")).isEqualTo("COP");
        assertThat(withMoney.number("/balance")).isEqualTo(3_000);
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        assertThat(api.get(path).expect(200).string("/status")).isEqualTo("active");
        organization.entry(wallet.accountId(), bank, 3_000);
        Api.Reply closed = api.post(path + "/close", null).expect(200);
        assertThat(closed.string("/status")).isEqualTo("closed");
        assertThat(closed.string("/account/status"))
                .as("the wallet's status is its account's")
                .isEqualTo("closed");
        assertThat(closed.string("/closedAt")).isNotNull();
        Api.Reply closedAgain = api.post(path + "/close", null).expect(200);
        assertThat(closedAgain.string("/closedAt"))
                .as("closing it again changes nothing")
                .isEqualTo(closed.string("/closedAt"));
        Footprint whileClosed = Footprint.of(organization.id);
        refusal(
                record(api, TestOrg.entryBody("To a closed wallet", bank, wallet.accountId(), 500)),
                422,
                "account-closed");
        assertThat(Footprint.of(organization.id)).isEqualTo(whileClosed);
        Api.Reply reopened = api.post(path + "/reopen", null).expect(200);
        assertThat(reopened.string("/status")).isEqualTo("active");
        assertThat(reopened.string("/account/status")).isEqualTo("active");
        assertThat(reopened.string("/closedAt")).isNull();
        assertThat(api.post(path + "/reopen", null).expect(200).string("/status"))
                .as("reopening it again")
                .isEqualTo("active");
        organization.fund(wallet, 500);
        assertThat(api.get(path).expect(200).number("/account/balance/balance")).isEqualTo(500);
        Invariants.hold(organization.id);
    }

    @Test
    void aReferenceBelongsToAHolderOfOneKindAndAWalletIsOnlyInASupportedCurrency() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet customer = organization.wallet("customer");
        Footprint before = Footprint.of(organization.id);
        long walletsBefore = wallets(organization.id);
        long chart = accounts(organization.id);
        Map<String, Object> otherKind = walletBody("merchant", customer.reference(), "Synthetic merchant", "COP");
        Api.Reply mismatch = refusal(api.post("/api/v1/wallets", otherKind), 409, "holder-kind-mismatch");
        assertThat(mismatch.string("/holderKind"))
                .as("the kind the reference belongs to")
                .isEqualTo("customer");
        Map<String, Object> unsupported = walletBody("customer", reference(), "Synthetic holder", "XTS");
        refusal(api.post("/api/v1/wallets", unsupported), 422, "currency-not-supported");
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        assertThat(wallets(organization.id)).as("no wallet was created").isEqualTo(walletsBefore);
        assertThat(accounts(organization.id)).as("no account was created").isEqualTo(chart);
    }

    @Test
    void theWalletListAndTheAccountAndWalletPathsRefuseParametersThatAreNotValid() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        Map<String, String> refusals = new LinkedHashMap<>();
        refusals.put("/api/v1/wallets?holderKind=partner", "holderKind");
        refusals.put("/api/v1/wallets?status=frozen", "status");
        refusals.put("/api/v1/wallets?currency=PESOS", "currency");
        refusals.put("/api/v1/wallets?limit=0", "limit");
        refusals.put("/api/v1/wallets?limit=201", "limit");
        refusals.put("/api/v1/wallets?limit=many", "limit");
        refusals.put("/api/v1/wallets?cursor=not-a-cursor", "cursor");
        refusals.put("/api/v1/wallets?q=" + "x".repeat(101), "q");
        refusals.put("/api/v1/accounts/not-an-identifier", "accountId");
        refusals.put("/api/v1/wallets/not-an-identifier", "walletId");
        refusals.forEach((path, parameter) -> invalidParameter(api, path, parameter));
        refusal(api.get("/api/v1/accounts/" + UUID.randomUUID()), 404, "account-not-found");
        refusal(api.post("/api/v1/accounts/" + UUID.randomUUID() + "/close", null), 404, "account-not-found");
        refusal(api.get("/api/v1/wallets/" + UUID.randomUUID()), 404, "wallet-not-found");
        refusal(api.post("/api/v1/wallets/" + UUID.randomUUID() + "/close", null), 404, "wallet-not-found");
        String matchingNothing = "/api/v1/wallets?limit=200&holderKind=merchant&status=closed&currency=cop";
        assertThat(api.get(matchingNothing).expect(200).at("/items"))
                .as("valid filters that match nothing")
                .isEmpty();
    }

    /**
     * The wallet search looks for the text inside the holder's name and reference, whatever its case.
     * It is not accent-insensitive: a holder named Gómez is found by "Gómez" and by "gómez", and
     * "Gomez" finds nothing. The test records that behaviour as it stands.
     */
    @Test
    void aHolderNamedWithAnAccentIsFoundByTheNameWithItsAccentAndNotWithoutIt() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID accented = customerWallet(api, "Synthetic Gómez holder");
        UUID other = customerWallet(api, "Synthetic other holder");
        assertThat(walletIds(api, "Gómez")).containsExactly(accented);
        assertThat(walletIds(api, "gómez")).as("whatever its case").containsExactly(accented);
        // By design the search is not accent-insensitive: the text is compared as it is, with no
        // unaccenting, so the name written without its accent finds nothing.
        assertThat(walletIds(api, "Gomez")).isEmpty();
        assertThat(walletIds(api, "Synthetic")).containsExactlyInAnyOrder(accented, other);
    }

    // Entries

    @Test
    void anEntryHasFromTwoToAHundredLines() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID bank = organization.account("payout_bank");
        UUID capital = organization.account("capital");
        Footprint before = Footprint.of(organization.id);
        Api.Reply none = refusal(record(api, entry("No lines", List.of())), 422, "too-few-lines");
        assertThat(none.number("/minimum")).isEqualTo(2);
        List<Map<String, Object>> single = List.of(line(bank, "debit", 1_000, "COP"));
        Api.Reply one = refusal(record(api, entry("One line", single)), 422, "too-few-lines");
        assertThat(one.number("/minimum")).isEqualTo(2);
        Api.Reply many =
                refusal(record(api, entry("A hundred and one lines", ones(bank, capital, 100))), 422, "too-many-lines");
        assertThat(many.number("/maximum")).isEqualTo(100);
        assertThat(Footprint.of(organization.id)).as("nothing was written").isEqualTo(before);
        Api.Reply hundred =
                record(api, entry("A hundred lines", ones(bank, capital, 99))).expect(201);
        assertThat(hundred.at("/lines")).hasSize(100);
        Invariants.hold(organization.id);
    }

    @Test
    void eachLineNamesAPostingAccountOfTheOrganizationInThatAccountsCurrency() {
        TestOrg organization = TestOrg.create();
        TestOrg other = TestOrg.create();
        Api api = organization.api();
        UUID bank = organization.account("payout_bank");
        UUID capital = organization.account("capital");
        UUID expenses = group(api, "expenses");
        UUID unknown = UUID.randomUUID();
        UUID foreign = other.account("capital");
        Footprint before = Footprint.of(organization.id);
        Api.Reply missing = refusal(
                record(api, TestOrg.entryBody("An unknown account", bank, unknown, 1_000)), 422, "unknown-account");
        assertThat(missing.string("/pointer")).isEqualTo("#/lines/1/accountId");
        assertThat(missing.string("/accountId")).isEqualTo(unknown.toString());
        Map<String, Object> elsewhereBody = TestOrg.entryBody("Another organization's account", bank, foreign, 1_000);
        Api.Reply elsewhere = refusal(record(api, elsewhereBody), 422, "unknown-account");
        assertThat(elsewhere.string("/pointer")).isEqualTo("#/lines/1/accountId");
        assertThat(elsewhere.string("/accountId")).isEqualTo(foreign.toString());
        Api.Reply onGroup = refusal(
                record(api, TestOrg.entryBody("A group", expenses, capital, 1_000)), 422, "not-a-posting-account");
        assertThat(onGroup.string("/pointer")).isEqualTo("#/lines/0/accountId");
        assertThat(onGroup.string("/accountId")).isEqualTo(expenses.toString());
        List<Map<String, Object>> dollars =
                List.of(line(bank, "debit", 1_000, "USD"), line(capital, "credit", 1_000, "USD"));
        Api.Reply mismatch =
                refusal(record(api, entry("Dollars on accounts in pesos", dollars)), 422, "currency-mismatch");
        assertThat(mismatch.string("/pointer")).isEqualTo("#/lines/0/currency");
        assertThat(mismatch.string("/accountId")).isEqualTo(bank.toString());
        assertThat(mismatch.string("/accountCurrency")).isEqualTo("COP");
        assertThat(Footprint.of(organization.id)).as("nothing was written").isEqualTo(before);
    }

    /**
     * An amount is from 1 to the limit on every line, and so is an entry's total in each currency:
     * lines within the limit whose total passes it are refused, and the limit in two currencies at
     * once is taken.
     */
    @Test
    void anAmountIsFromOneToTheLimitOnEachLineAndSoIsTheTotalOfEachCurrency() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID bank = organization.account("payout_bank");
        UUID capital = organization.account("capital");
        UUID railCosts = organization.account("rail_costs");
        UUID feeIncome = organization.account("fee_income");
        Footprint before = Footprint.of(organization.id);
        for (long amount : new long[] {0, -1_000}) {
            List<Map<String, Object>> lines =
                    List.of(line(bank, "debit", amount, "COP"), line(capital, "credit", amount, "COP"));
            Api.Reply onLine = refusal(record(api, entry("An amount out of range", lines)), 422, "amount-out-of-range");
            assertThat(onLine.string("/pointer")).isEqualTo("#/lines/0/amount");
            assertThat(onLine.number("/minimum")).isEqualTo(1);
            assertThat(onLine.number("/maximum")).isEqualTo(LARGEST);
        }
        List<Map<String, Object>> past = List.of(
                line(bank, "debit", LARGEST, "COP"),
                line(railCosts, "debit", LARGEST, "COP"),
                line(capital, "credit", LARGEST, "COP"),
                line(feeIncome, "credit", LARGEST, "COP"));
        Api.Reply total = refusal(record(api, entry("A total past the limit", past)), 422, "amount-out-of-range");
        assertThat(total.string("/pointer")).as("the lines as a whole").isEqualTo("#/lines");
        assertThat(Footprint.of(organization.id)).as("nothing was written").isEqualTo(before);
        UUID bankInDollars = systemAccount(api, "payout_bank", "USD");
        UUID costsInDollars = systemAccount(api, "bank_costs", "USD");
        List<Map<String, Object>> both = List.of(
                line(bank, "debit", LARGEST, "COP"),
                line(capital, "credit", LARGEST, "COP"),
                line(costsInDollars, "debit", LARGEST, "USD"),
                line(bankInDollars, "credit", LARGEST, "USD"));
        record(api, entry("The limit in each of two currencies", both)).expect(201);
        Invariants.hold(organization.id);
    }

    @Test
    void aDecimalWhereAnAmountIsExpectedIsRefusedAndNeverTruncated() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID bank = organization.account("payout_bank");
        UUID capital = organization.account("capital");
        String template = "{'description':'A decimal amount','lines':["
                + "{'accountId':'%s','side':'debit','amount':%s,'currency':'COP'},"
                + "{'accountId':'%s','side':'credit','amount':%s,'currency':'COP'}]}";
        Footprint before = Footprint.of(organization.id);
        for (String amount : List.of("1500.5", "1500.0", "1.5E3")) {
            refusal(record(api, json(template.formatted(bank, amount, capital, amount))), 400, "malformed-request");
        }
        assertThat(Footprint.of(organization.id)).as("nothing was written").isEqualTo(before);
        Api.Reply whole = record(api, json(template.formatted(bank, "1500", capital, "1500")))
                .expect(201);
        assertThat(whole.number("/lines/0/amount"))
                .as("the same entry with a whole number")
                .isEqualTo(1_500);
    }

    /**
     * A write that moves money needs its key: without one it is refused before anything runs, and so
     * is a key outside 8 to 128 letters, digits, dots, underscores, colons or hyphens; both lengths at
     * the edges are taken, and a key sent bare and the same key as a Structured Field string are one.
     */
    @Test
    void aWriteThatMovesMoneyNeedsAKeyOfTheDocumentedShapeSentBareOrQuoted() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID bank = organization.account("payout_bank");
        UUID capital = organization.account("capital");
        UUID recorded = organization.entry(bank, capital, 1_000);
        String reverse = "/api/v1/entries/" + recorded + "/reverse";
        Object body = TestOrg.entryBody("A keyed entry", bank, capital, 2_000);
        Footprint before = Footprint.of(organization.id);
        refusal(api.post(reverse, Map.of("description", "Without a key")), 400, "idempotency-key-required");
        List<String> malformed =
                List.of("seven77", "k".repeat(129), "has space", "slash/not/allowed", "\"unclosed-quote");
        for (String key : malformed) {
            refusal(bare(api, "/api/v1/entries", body, key), 400, "idempotency-key-invalid");
        }
        Api.Reply shortKey = bare(api, reverse, Map.of("description", "A key too short"), "short");
        refusal(shortKey, 400, "idempotency-key-invalid");
        assertThat(Footprint.of(organization.id)).as("nothing was written").isEqualTo(before);
        bare(api, "/api/v1/entries", TestOrg.entryBody("The shortest key", bank, capital, 8), "eight.k8")
                .expect(201);
        bare(api, "/api/v1/entries", TestOrg.entryBody("The longest key", bank, capital, 128), "k".repeat(128))
                .expect(201);
        String key = "bare-" + UUID.randomUUID();
        Api.Reply sentBare = bare(api, "/api/v1/entries", body, key).expect(201);
        Api.Reply sentQuoted = api.post("/api/v1/entries", body, key).expect(201);
        assertThat(sentQuoted.replayed())
                .as("the same key in its two spellings")
                .isTrue();
        assertThat(sentQuoted.id()).isEqualTo(sentBare.id());
        assertThat(api.get("/api/v1/entries/" + recorded).expect(200).string("/reversedBy"))
                .isNull();
        Invariants.hold(organization.id);
    }

    @Test
    void anEntryOfAnotherOrganizationOrOfNoneIsNotFoundToReadOrToReverse() {
        TestOrg organization = TestOrg.create();
        TestOrg other = TestOrg.create();
        Api api = organization.api();
        UUID foreign = other.entry(other.account("payout_bank"), other.account("capital"), 1_000);
        Footprint before = Footprint.of(organization.id);
        Footprint theirs = Footprint.of(other.id);
        for (UUID entry : List.of(UUID.randomUUID(), foreign)) {
            refusal(api.get("/api/v1/entries/" + entry), 404, "entry-not-found");
            Api.Reply reversal = api.post(
                    "/api/v1/entries/" + entry + "/reverse",
                    Map.of("description", "Synthetic reversal of what is not there"),
                    Keys.fresh());
            refusal(reversal, 404, "entry-not-found");
        }
        invalidParameter(api, "/api/v1/entries/not-an-identifier", "entryId");
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        assertThat(Footprint.of(other.id))
                .as("the other organization's entry was not reversed")
                .isEqualTo(theirs);
    }

    /**
     * The entry list: newest first; filtered by an account's lines, by kind and by a period (from
     * inclusive, to exclusive), the filters combined; and walked page by page with its cursor, every
     * entry once, the last page with no cursor. The clock stops at three instants a second apart, one
     * entry at each.
     */
    @Test
    void theEntryListFiltersByAccountKindAndPeriodAndIsWalkedPageByPage() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID bank = organization.account("payout_bank");
        UUID capital = organization.account("capital");
        TestOrg.Wallet wallet = organization.wallet("customer");
        Instant first = TestApplication.CLOCK.freeze();
        UUID manual = organization.entry(bank, capital, 1_000);
        Instant second = TestApplication.CLOCK.freezeAt(first.plusSeconds(1));
        UUID funding = organization.fund(wallet, 2_000);
        Instant third = TestApplication.CLOCK.freezeAt(first.plusSeconds(2));
        UUID reversal = api.post(
                        "/api/v1/entries/" + manual + "/reverse",
                        Map.of("description", "Synthetic reversal"),
                        Keys.fresh())
                .expect(201)
                .id();
        TestApplication.CLOCK.resume();
        assertThat(entryIds(api, "limit=50")).as("newest first").containsExactly(reversal, funding, manual);
        assertThat(entryIds(api, "accountId=" + wallet.accountId())).containsExactly(funding);
        assertThat(entryIds(api, "accountId=" + capital)).containsExactly(reversal, manual);
        assertThat(entryIds(api, "kind=reversal")).containsExactly(reversal);
        assertThat(entryIds(api, "kind=manual")).containsExactly(funding, manual);
        assertThat(entryIds(api, "from=" + second)).as("from is inclusive").containsExactly(reversal, funding);
        assertThat(entryIds(api, "to=" + second)).as("to is exclusive").containsExactly(manual);
        assertThat(entryIds(api, "from=" + second + "&to=" + third)).containsExactly(funding);
        assertThat(entryIds(api, "kind=manual&from=" + second)).containsExactly(funding);
        assertThat(entryIds(api, "accountId=" + capital + "&kind=manual")).containsExactly(manual);
        List<UUID> walked = new ArrayList<>();
        int pages = 0;
        String cursor = null;
        do {
            String next = cursor == null ? "" : "&cursor=" + encode(cursor);
            JsonNode page =
                    api.get("/api/v1/entries?limit=1" + next).expect(200).json();
            walked.addAll(ids(page));
            cursor = nextCursor(page);
            pages++;
            assertThat(pages).as("the pages end").isLessThanOrEqualTo(3);
        } while (cursor != null);
        assertThat(walked).as("one entry per page, each once").containsExactly(reversal, funding, manual);
        JsonNode filtered =
                api.get("/api/v1/entries?kind=manual&limit=1").expect(200).json();
        assertThat(ids(filtered)).containsExactly(funding);
        assertThat(nextCursor(filtered))
                .as("a filtered page with more after it has a cursor")
                .isNotNull();
        String after = encode(nextCursor(filtered));
        JsonNode last = api.get("/api/v1/entries?kind=manual&limit=1&cursor=" + after)
                .expect(200)
                .json();
        assertThat(ids(last)).as("the cursor keeps the filter").containsExactly(manual);
        assertThat(nextCursor(last)).as("the last page has no cursor").isNull();
        Invariants.hold(organization.id);
    }

    @Test
    void theEntryListRefusesALimitAKindAPeriodACursorOrAnAccountThatAreNotValid() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        Instant start = TestApplication.CLOCK.instant();
        Instant end = start.plusSeconds(60);
        Map<String, String> refusals = new LinkedHashMap<>();
        refusals.put("/api/v1/entries?limit=0", "limit");
        refusals.put("/api/v1/entries?limit=201", "limit");
        refusals.put("/api/v1/entries?limit=many", "limit");
        refusals.put("/api/v1/entries?kind=sideways", "kind");
        refusals.put("/api/v1/entries?from=yesterday", "from");
        refusals.put("/api/v1/entries?to=tomorrow", "to");
        refusals.put("/api/v1/entries?from=" + end + "&to=" + start, "to");
        refusals.put("/api/v1/entries?from=" + start + "&to=" + start, "to");
        refusals.put("/api/v1/entries?cursor=not-a-cursor", "cursor");
        refusals.put("/api/v1/entries?accountId=not-an-identifier", "accountId");
        refusals.forEach((path, parameter) -> invalidParameter(api, path, parameter));
        String atTheLimits = "/api/v1/entries?limit=200&kind=manual&from=" + start + "&to=" + end;
        assertThat(api.get(atTheLimits).expect(200).at("/items"))
                .as("the limits themselves are taken")
                .isEmpty();
    }

    // Idempotency keys

    /**
     * Creating an organization (its key scoped to the person) and inviting a member (scoped to the
     * organization) take an optional key: the same request again with it is answered as a replay and
     * creates nothing more.
     */
    @Test
    void anOrganizationAndAnInvitationAskedForTwiceWithOneKeyAreCreatedOnce() {
        TestOrg organization = TestOrg.create();
        Api person = organization.owner().in(null);
        String name = "Synthetic organization " + UUID.randomUUID();
        String key = Keys.fresh();
        Api.Reply first =
                person.post("/api/v1/organizations", Map.of("name", name), key).expect(201);
        Api.Reply second =
                person.post("/api/v1/organizations", Map.of("name", name), key).expect(201);
        assertThat(first.replayed()).isFalse();
        assertThat(second.replayed()).isTrue();
        assertThat(second.bytes()).isEqualTo(first.bytes());
        JsonNode mine = person.get("/api/v1/organizations").expect(200).at("/items");
        assertThat(count(mine, "name", name))
                .as("one organization of that name")
                .isEqualTo(1);
        Api owner = organization.owner();
        String email = registeredEmail();
        Map<String, Object> invitation = Map.of("email", email, "role", "viewer");
        String invitationKey = Keys.fresh();
        Api.Reply invited = owner.post("/api/v1/organization/invitations", invitation, invitationKey)
                .expect(201);
        Api.Reply repeated = owner.post("/api/v1/organization/invitations", invitation, invitationKey)
                .expect(201);
        assertThat(invited.replayed()).isFalse();
        assertThat(repeated.replayed()).isTrue();
        assertThat(repeated.bytes()).isEqualTo(invited.bytes());
        refusal(owner.post("/api/v1/organization/invitations", invitation), 409, "already-invited");
        JsonNode open =
                owner.get("/api/v1/organization/invitations").expect(200).at("/items");
        assertThat(count(open, "email", email)).as("one invitation").isEqualTo(1);
    }

    /**
     * Creating an account or a wallet takes an optional key: the same request again with it is a
     * replay of the first answer, not the conflict the same request without a key meets, and one key
     * is kept for each.
     */
    @Test
    void anAccountAndAWalletAskedForTwiceWithOneKeyAreCreatedOnce() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        Map<String, Object> account =
                accountBody(group(api, "expenses"), "5000.KEYED", "Synthetic keyed costs", "posting", "COP", null);
        Map<String, Object> wallet = walletBody("merchant", reference(), "Synthetic keyed merchant", "COP");
        String accountKey = Keys.fresh();
        String walletKey = Keys.fresh();
        Footprint before = Footprint.of(organization.id);
        Api.Reply created = api.post("/api/v1/accounts", account, accountKey).expect(201);
        Api.Reply createdAgain =
                api.post("/api/v1/accounts", account, accountKey).expect(201);
        assertThat(created.replayed()).isFalse();
        assertThat(createdAgain.replayed()).isTrue();
        assertThat(createdAgain.bytes()).isEqualTo(created.bytes());
        assertThat(createdAgain.headers().firstValue("Location"))
                .isEqualTo(created.headers().firstValue("Location"));
        refusal(api.post("/api/v1/accounts", account), 409, "account-code-taken");
        Api.Reply opened = api.post("/api/v1/wallets", wallet, walletKey).expect(201);
        Api.Reply openedAgain = api.post("/api/v1/wallets", wallet, walletKey).expect(201);
        assertThat(opened.replayed()).isFalse();
        assertThat(openedAgain.replayed()).isTrue();
        assertThat(openedAgain.bytes()).isEqualTo(opened.bytes());
        Api.Reply unkeyed = refusal(api.post("/api/v1/wallets", wallet), 409, "wallet-already-exists");
        assertThat(unkeyed.string("/walletId")).isEqualTo(opened.id().toString());
        assertThat(Footprint.of(organization.id).keys() - before.keys())
                .as("one key kept per write")
                .isEqualTo(2);
    }

    /**
     * The fingerprint is taken over the canonical JSON: the same body with its members in another
     * order and other whitespace, sent with the same key, is the same request and is answered as a
     * replay; the order of the lines is part of the request, so the same lines in another order are
     * another request, and the key is refused for it.
     */
    @Test
    void theSameBodySpelledInAnotherOrderAndSpacingIsAReplayButLinesInAnotherOrderAreAnotherRequest() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID bank = organization.account("payout_bank");
        UUID capital = organization.account("capital");
        String compact = json(("{'description':'Canonical form','lines':["
                        + "{'accountId':'%s','side':'debit','amount':1500,'currency':'COP'},"
                        + "{'accountId':'%s','side':'credit','amount':1500,'currency':'COP'}]}")
                .formatted(bank, capital));
        String spread = """
                {
                  "lines" : [
                    { "currency" : "COP", "amount" : 1500, "side" : "debit", "accountId" : "%s" },
                    {"side":"credit",   "currency":"COP","accountId":"%s","amount":1500}
                  ],
                  "description" : "Canonical form"
                }
                """.formatted(bank, capital);
        String swapped = json(("{'description':'Canonical form','lines':["
                        + "{'accountId':'%s','side':'credit','amount':1500,'currency':'COP'},"
                        + "{'accountId':'%s','side':'debit','amount':1500,'currency':'COP'}]}")
                .formatted(capital, bank));
        String key = Keys.fresh();
        Footprint before = Footprint.of(organization.id);
        Api.Reply first = api.post("/api/v1/entries", compact, key).expect(201);
        Api.Reply respelled = api.post("/api/v1/entries", spread, key).expect(201);
        assertThat(respelled.replayed())
                .as("the same request, spelled otherwise")
                .isTrue();
        assertThat(respelled.bytes()).isEqualTo(first.bytes());
        refusal(api.post("/api/v1/entries", swapped, key), 422, "idempotency-key-reused");
        Footprint after = Footprint.of(organization.id);
        assertThat(after.entries() - before.entries()).as("one entry").isEqualTo(1);
        assertThat(after.keys() - before.keys()).as("one key").isEqualTo(1);
        Invariants.hold(organization.id);
    }

    /**
     * A key's lifetime: it is kept until 24 hours after its first use and honoured within them, the
     * purge leaving it; once they have passed, the worker's purge deletes it and the same key runs a
     * new write.
     */
    @Test
    void aKeyIsHonouredWithinItsDayAndThePurgeDeletesItOnceTheDayHasPassed() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String key = Keys.fresh();
        Object body = TestOrg.entryBody(
                "A key's day", organization.account("payout_bank"), organization.account("capital"), 4_400);
        Api.Reply first = api.post("/api/v1/entries", body, key).expect(201);
        assertThat(keyRows(organization.id, key)).isEqualTo(1);
        assertThat(keyLifetimeSeconds(organization.id, key))
                .as("kept for 24 hours")
                .isEqualTo(86_400);
        TestApplication.CLOCK.advance(Duration.ofHours(23));
        Jobs.purgeIdempotencyKeys();
        assertThat(keyRows(organization.id, key))
                .as("the purge leaves a key within its lifetime")
                .isEqualTo(1);
        Api.Reply within = api.post("/api/v1/entries", body, key).expect(201);
        assertThat(within.replayed()).isTrue();
        assertThat(within.id()).isEqualTo(first.id());
        TestApplication.CLOCK.advance(Duration.ofHours(1).plusMinutes(1));
        Jobs.purgeIdempotencyKeys();
        assertThat(keyRows(organization.id, key))
                .as("the purge deletes it past its lifetime")
                .isZero();
        Footprint before = Footprint.of(organization.id);
        Api.Reply after = api.post("/api/v1/entries", body, key).expect(201);
        assertThat(after.replayed()).isFalse();
        assertThat(after.id()).as("the same key runs a new write").isNotEqualTo(first.id());
        assertThat(Footprint.of(organization.id).entries() - before.entries()).isEqualTo(1);
        Invariants.hold(organization.id);
    }

    // Helpers

    /** The reply, after checking that it is a refusal with that status and that problem type. */
    private static Api.Reply refusal(Api.Reply reply, int status, String problem) {
        assertThat(reply.status()).as(reply.text()).isEqualTo(status);
        assertThat(reply.problem()).as(reply.text()).isEqualTo(problem);
        return reply;
    }

    /** An invalid-request answer with one field error, at that pointer and with that code. */
    private static void fieldError(Api.Reply reply, String pointer, String code) {
        refusal(reply, 400, "invalid-request");
        assertThat(reply.at("/errors")).as(reply.text()).hasSize(1);
        assertThat(reply.string("/errors/0/pointer")).isEqualTo(pointer);
        assertThat(reply.string("/errors/0/code")).isEqualTo(code);
    }

    private static void invalidParameter(Api api, String path, String parameter) {
        Api.Reply reply = api.get(path);
        assertThat(reply.status()).as(path + " → " + reply.text()).isEqualTo(400);
        assertThat(reply.problem()).as(path).isEqualTo("invalid-parameter");
        assertThat(reply.string("/parameter")).as(path).isEqualTo(parameter);
    }

    private static JsonNode chart(Api api) {
        return api.get("/api/v1/accounts").expect(200).at("/items");
    }

    /** The system group of that purpose (groups have no currency). */
    private static UUID group(Api api, String purpose) {
        return groupIn(chart(api), purpose);
    }

    private static UUID groupIn(JsonNode chart, String purpose) {
        for (JsonNode account : chart) {
            if (purpose.equals(text(account, "purpose")) && "group".equals(text(account, "kind"))) {
                return UUID.fromString(text(account, "id"));
            }
        }
        throw new AssertionError("The chart has no " + purpose + " group");
    }

    private static UUID systemAccount(Api api, String purpose, String currency) {
        for (JsonNode account : chart(api)) {
            if (purpose.equals(text(account, "purpose")) && currency.equals(text(account, "currency"))) {
                return UUID.fromString(text(account, "id"));
            }
        }
        throw new AssertionError("The chart has no " + purpose + " account in " + currency);
    }

    private static JsonNode item(JsonNode chart, UUID accountId) {
        for (JsonNode account : chart) {
            if (accountId.toString().equals(text(account, "id"))) {
                return account;
            }
        }
        throw new AssertionError("The chart does not list " + accountId);
    }

    /** A group's totals, one text per currency: its balance, what is held and what is available. */
    private static List<String> totals(JsonNode group) {
        List<String> totals = new ArrayList<>();
        for (JsonNode total : group.path("totals")) {
            totals.add(text(total, "currency") + " " + total.path("balance").asLong() + " held "
                    + total.path("held").asLong() + " available "
                    + total.path("available").asLong());
        }
        return totals;
    }

    /** A member's text, or null when it is absent or null. */
    private static String text(JsonNode node, String member) {
        JsonNode value = node.path(member);
        return value.isMissingNode() || value.isNull() ? null : value.asString();
    }

    private static boolean absent(JsonNode node) {
        return node.isMissingNode() || node.isNull();
    }

    private static Map<String, Object> accountBody(
            UUID parentId, String code, String name, String kind, String currency, String constraint) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("parentId", parentId);
        body.put("code", code);
        body.put("name", name);
        body.put("kind", kind);
        if (currency != null) {
            body.put("currency", currency);
        }
        if (constraint != null) {
            body.put("balanceConstraint", constraint);
        }
        return body;
    }

    private static Api.Reply createAccount(
            Api api, UUID parentId, String code, String name, String kind, String currency, String constraint) {
        return api.post("/api/v1/accounts", accountBody(parentId, code, name, kind, currency, constraint));
    }

    private static String status(Api api, UUID accountId) {
        return api.get("/api/v1/accounts/" + accountId).expect(200).string("/status");
    }

    /** A rename, a close and a reopen of the account through the chart, in that order. */
    private static List<Api.Reply> changes(Api api, UUID accountId) {
        String path = "/api/v1/accounts/" + accountId;
        Api.Reply renamed = api.patch(path, Map.of("name", "Synthetic new name"));
        Api.Reply closed = api.post(path + "/close", null);
        Api.Reply reopened = api.post(path + "/reopen", null);
        return List.of(renamed, closed, reopened);
    }

    private static Map<String, Object> walletBody(String kind, String reference, String name, String currency) {
        return Map.of(
                "holder", Map.of("kind", kind, "externalReference", reference, "name", name), "currency", currency);
    }

    /** A fresh external reference, with nothing in it that a search of these tests looks for. */
    private static String reference() {
        return "SYN-" + UUID.randomUUID();
    }

    /** A new customer wallet in COP, for a new holder of that name. */
    private static UUID customerWallet(Api api, String name) {
        return api.post("/api/v1/wallets", walletBody("customer", reference(), name, "COP"))
                .expect(201)
                .id();
    }

    private static List<UUID> walletIds(Api api, String search) {
        return ids(api.get("/api/v1/wallets?q=" + encode(search)).expect(200).json());
    }

    private static Map<String, Object> line(UUID accountId, String side, long amount, String currency) {
        return Map.of("accountId", accountId, "side", side, "amount", amount, "currency", currency);
    }

    private static Map<String, Object> entry(String description, List<Map<String, Object>> lines) {
        return Map.of("description", description, "lines", lines);
    }

    /** {@code debits} debit lines of one minor unit each and one credit line of their sum, in COP. */
    private static List<Map<String, Object>> ones(UUID debit, UUID credit, int debits) {
        List<Map<String, Object>> lines = new ArrayList<>();
        for (int index = 0; index < debits; index++) {
            lines.add(line(debit, "debit", 1, "COP"));
        }
        lines.add(line(credit, "credit", debits, "COP"));
        return lines;
    }

    /** JSON written with single quotes, for legibility. */
    private static String json(String singleQuoted) {
        return singleQuoted.replace('\'', '"');
    }

    /** Records an entry with a fresh key. */
    private static Api.Reply record(Api api, Object body) {
        return api.post("/api/v1/entries", body, Keys.fresh());
    }

    /** Sends the write with its key bare, not as a Structured Field string. */
    private static Api.Reply bare(Api api, String path, Object body, String key) {
        return api.request("POST", path)
                .body(body)
                .header("Idempotency-Key", key)
                .send();
    }

    private static List<UUID> entryIds(Api api, String query) {
        return ids(api.get("/api/v1/entries?" + query).expect(200).json());
    }

    /** The identifiers of a page's items, in its order. */
    private static List<UUID> ids(JsonNode page) {
        List<UUID> ids = new ArrayList<>();
        for (JsonNode item : page.path("items")) {
            ids.add(UUID.fromString(text(item, "id")));
        }
        return ids;
    }

    private static String nextCursor(JsonNode page) {
        return text(page, "nextCursor");
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    private static long accounts(UUID organizationId) {
        return TestApplication.jdbc()
                .sql("SELECT count(*) FROM accounts.accounts WHERE organization_id = :org")
                .param("org", organizationId)
                .query(Long.class)
                .single();
    }

    private static long wallets(UUID organizationId) {
        return TestApplication.jdbc()
                .sql("SELECT count(*) FROM accounts.wallets WHERE organization_id = :org")
                .param("org", organizationId)
                .query(Long.class)
                .single();
    }

    private static long keyRows(UUID organizationId, String key) {
        return TestApplication.jdbc()
                .sql("""
                        SELECT count(*) FROM common.idempotency_keys
                        WHERE scope_kind = 'organization' AND scope_id = :org AND idempotency_key = :key""")
                .param("org", organizationId)
                .param("key", key)
                .query(Long.class)
                .single();
    }

    private static long keyLifetimeSeconds(UUID organizationId, String key) {
        return TestApplication.jdbc()
                .sql("""
                        SELECT extract(epoch FROM expires_at - created_at)::bigint
                        FROM common.idempotency_keys
                        WHERE scope_kind = 'organization' AND scope_id = :org AND idempotency_key = :key""")
                .param("org", organizationId)
                .param("key", key)
                .query(Long.class)
                .single();
    }

    /** Registers a person through the API, as anybody does, and answers their email. */
    private static String registeredEmail() {
        Api browser = Api.anonymous();
        browser.get("/api/v1/auth/csrf").expect(204);
        String email = "person-" + UUID.randomUUID() + "@example.test";
        browser.post(
                        "/api/v1/auth/register",
                        Map.of(
                                "email",
                                email,
                                "displayName",
                                "Synthetic person",
                                "password",
                                TestOrg.PASSWORD,
                                "organizationName",
                                "Synthetic own organization"))
                .expect(201);
        return email;
    }

    /** How many of the items have that value in that member. */
    private static long count(JsonNode items, String member, String value) {
        long count = 0;
        for (JsonNode item : items) {
            if (value.equals(text(item, member))) {
                count++;
            }
        }
        return count;
    }
}
