package com.iamcesarcuellar.ledger.tests.edgecases;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Footprint;
import com.iamcesarcuellar.ledger.testing.Invariants;
import com.iamcesarcuellar.ledger.testing.Jobs;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.Scenario;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * What the API answers about holds and prices at their edges, one behavior per test. Holds: one the
 * organization does not have; accounts that take none, and why; an unknown account, another currency, and
 * amounts and expiries out of range; captures that take more than their hold, whose destinations do not add
 * up, name the held account or one account twice, or name none or too many; the list's filters and pages;
 * resolved holds that are not released; a capture split three ways, one refused by a destination that may not
 * go negative, one without a description and one sent again with its key; the account of no wallet; and the
 * totals of groups. Prices: a rule not found and an eleventh one switched on; release delays out of range;
 * exceptions of a wallet that is no merchant's; the agent's NIT; fields out of range or missing; a fee and an
 * exception ended; a rule switched off; a fee's bounds; withholdings that alone do not fit; changes sent again
 * with their key; the summary of a year without payments; and a merchant's own release delay.
 */
@Tag("edge-cases")
class HoldAndPricingAnswersTest {

    private static final ZoneId COLOMBIA = ZoneId.of("America/Bogota");
    /** One more than the largest amount the ledger takes (ADR 25). */
    private static final long TOO_LARGE = 1_000_000_000_000_000L;

    private static final long ONE_MINUTE = 60;
    private static final long ONE_HOUR = 3_600;
    private static final long ONE_DAY = 86_400;
    private static final long THIRTY_DAYS = 2_592_000;
    private static final String AGENT_NIT = "999000111-4";

    // Holds -----------------------------------------------------------------------------------------------------

    /** A hold of no organization and one of another organization answer alike: not found, and nothing changes. */
    @Test
    void aHoldThatIsNotTheOrganizationsIsNotFoundToReadCaptureOrRelease() {
        TestOrg organization = TestOrg.create();
        TestOrg other = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet merchant = organization.wallet("merchant");
        TestOrg.Wallet foreignWallet = other.wallet("customer");
        other.fund(foreignWallet, 10_000);
        UUID foreign = placeHold(
                other.api(), foreignWallet.accountId(), 1_000, "Synthetic hold of another organization", ONE_HOUR);
        Map<String, Object> captureBody = capture(1_000L, List.of(to(merchant.accountId(), 1_000)));
        Footprint before = Footprint.of(organization.id);
        Footprint otherBefore = Footprint.of(other.id);
        for (UUID hold : List.of(UUID.randomUUID(), foreign)) {
            refused(api.get("/api/v1/holds/" + hold), 404, "hold-not-found");
            refused(api.post("/api/v1/holds/" + hold + "/capture", captureBody, Keys.fresh()), 404, "hold-not-found");
            refused(api.post("/api/v1/holds/" + hold + "/release", null), 404, "hold-not-found");
        }
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        assertThat(Footprint.of(other.id)).isEqualTo(otherBefore);
        assertThat(other.api().get("/api/v1/holds/" + foreign).expect(200).string("/status"))
                .isEqualTo("active");
    }

    /**
     * Holds go only on active posting accounts that may not go negative: a group, a closed account, and accounts that
     * may go negative (a system account and one of the organization's own) each say why they take none.
     */
    @Test
    void anAccountThatTakesNoHoldsSaysWhyGroupClosedOrNoBalanceConstraint() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID wallets =
                UUID.fromString(group(chart(api), "customer_wallets").get("id").asString());
        UUID closed = postingAccount(api, "SHUT", "non_negative");
        assertThat(api.post("/api/v1/accounts/" + closed + "/close", null)
                        .expect(200)
                        .string("/status"))
                .isEqualTo("closed");
        UUID open = postingAccount(api, "OPEN", "none");
        UUID capital = organization.account("capital");
        Footprint before = Footprint.of(organization.id);
        takesNoHolds(api, wallets, "group");
        takesNoHolds(api, closed, "closed");
        takesNoHolds(api, open, "no_balance_constraint");
        takesNoHolds(api, capital, "no_balance_constraint");
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
    }

    @Test
    void aHoldOnAnUnknownAccountInAnotherCurrencyOrOfAnAmountOutOfRangeIsRefused() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        TestOrg.Wallet foreign = TestOrg.create().wallet("customer");
        organization.fund(wallet, 100_000);
        Footprint before = Footprint.of(organization.id);
        for (UUID unknown : List.of(UUID.randomUUID(), foreign.accountId())) {
            Api.Reply missing = refused(
                    api.post("/api/v1/holds", holdBody(unknown, 1_000, "COP", ONE_HOUR), Keys.fresh()),
                    422,
                    "unknown-account");
            assertThat(missing.string("/accountId")).isEqualTo(unknown.toString());
            assertThat(missing.string("/pointer")).isEqualTo("#/accountId");
        }
        Api.Reply dollars = refused(
                api.post("/api/v1/holds", holdBody(wallet.accountId(), 1_000, "USD", ONE_HOUR), Keys.fresh()),
                422,
                "currency-mismatch");
        assertThat(dollars.string("/accountCurrency")).isEqualTo("COP");
        assertThat(dollars.string("/pointer")).isEqualTo("#/currency");
        for (long amount : new long[] {0, -1, TOO_LARGE}) {
            Api.Reply outOfRange = refused(
                    api.post("/api/v1/holds", holdBody(wallet.accountId(), amount, "COP", ONE_HOUR), Keys.fresh()),
                    422,
                    "amount-out-of-range");
            assertThat(outOfRange.string("/pointer")).as("amount " + amount).isEqualTo("#/amount");
            assertThat(outOfRange.number("/maximum")).isEqualTo(TOO_LARGE - 1);
        }
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        assertThat(balance(api, wallet.accountId())).isEqualTo(List.of(100_000L, 0L, 100_000L));
    }

    @Test
    void aHoldLastsFromAMinuteToThirtyDaysAndAWeekWhenItSaysNothing() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        organization.fund(wallet, 100_000);
        Footprint before = Footprint.of(organization.id);
        for (long seconds : new long[] {ONE_MINUTE - 1, 0, -ONE_MINUTE, THIRTY_DAYS + 1}) {
            Api.Reply refusal = refused(
                    api.post("/api/v1/holds", holdBody(wallet.accountId(), 1_000, "COP", seconds), Keys.fresh()),
                    422,
                    "hold-expiry-out-of-range");
            assertThat(refusal.number("/minimum")).as(seconds + " seconds").isEqualTo(ONE_MINUTE);
            assertThat(refusal.number("/maximum")).isEqualTo(THIRTY_DAYS);
            assertThat(refusal.string("/pointer")).isEqualTo("#/expiresIn");
        }
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        assertThat(lifetime(api, wallet.accountId(), ONE_MINUTE)).isEqualTo(Duration.ofMinutes(1));
        assertThat(lifetime(api, wallet.accountId(), THIRTY_DAYS)).isEqualTo(Duration.ofDays(30));
        assertThat(lifetime(api, wallet.accountId(), null))
                .as("without expiresIn")
                .isEqualTo(Duration.ofDays(7));
        Invariants.hold(organization.id);
    }

    @Test
    void aCaptureTakesAllOfItsHoldOrLessIntoDestinationsThatAddUpToItWithAmountsInRange() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        UUID merchant = organization.wallet("merchant").accountId();
        UUID capital = organization.account("capital");
        organization.fund(wallet, 100_000);
        UUID hold = placeHold(api, wallet.accountId(), 10_000, "Synthetic hold to capture", ONE_HOUR);
        String path = "/api/v1/holds/" + hold + "/capture";
        Footprint before = Footprint.of(organization.id);
        Api.Reply more = refused(
                api.post(path, capture(10_001L, List.of(to(merchant, 10_001))), Keys.fresh()),
                422,
                "capture-exceeds-hold");
        assertThat(more.number("/amount")).isEqualTo(10_001);
        assertThat(more.number("/held")).isEqualTo(10_000);
        Api.Reply fewer = refused(
                api.post(path, capture(6_000L, List.of(to(merchant, 5_000))), Keys.fresh()),
                422,
                "capture-destinations-mismatch");
        assertThat(fewer.number("/captured")).isEqualTo(6_000);
        assertThat(fewer.number("/destinations")).isEqualTo(5_000);
        assertThat(fewer.number("/difference")).isEqualTo(-1_000);
        Api.Reply whole = refused(
                api.post(path, capture(null, List.of(to(merchant, 6_000), to(capital, 4_001))), Keys.fresh()),
                422,
                "capture-destinations-mismatch");
        assertThat(whole.number("/captured"))
                .as("without an amount it takes the whole hold")
                .isEqualTo(10_000);
        assertThat(whole.number("/difference")).isEqualTo(1);
        for (long amount : new long[] {0, -1, TOO_LARGE}) {
            Api.Reply captured = refused(
                    api.post(path, capture(amount, List.of(to(merchant, 1_000))), Keys.fresh()),
                    422,
                    "amount-out-of-range");
            assertThat(captured.string("/pointer")).as("amount " + amount).isEqualTo("#/amount");
        }
        Api.Reply nothing = refused(
                api.post(path, capture(1_000L, List.of(to(merchant, 1_000), to(capital, 0))), Keys.fresh()),
                422,
                "amount-out-of-range");
        assertThat(nothing.string("/pointer")).isEqualTo("#/destinations/1/amount");
        Api.Reply huge = refused(
                api.post(path, capture(null, List.of(to(merchant, TOO_LARGE))), Keys.fresh()),
                422,
                "amount-out-of-range");
        assertThat(huge.string("/pointer")).isEqualTo("#/destinations/0/amount");
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        assertThat(api.get("/api/v1/holds/" + hold).expect(200).string("/status"))
                .isEqualTo("active");
    }

    @Test
    void aCaptureGoesToOneToNinetyNineDestinationsOtherThanTheHeldAccountEachNamedOnce() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        UUID merchant = organization.wallet("merchant").accountId();
        organization.fund(wallet, 50_000);
        UUID hold = placeHold(api, wallet.accountId(), 1_000, "Synthetic hold with odd destinations", ONE_HOUR);
        String path = "/api/v1/holds/" + hold + "/capture";
        List<Map<String, Object>> hundred = new ArrayList<>();
        for (int index = 0; index < 100; index++) {
            hundred.add(to(merchant, 10));
        }
        Footprint before = Footprint.of(organization.id);
        invalidField(
                api.post(path, capture(1_000L, List.of(to(wallet.accountId(), 1_000))), Keys.fresh()),
                "#/destinations/0/accountId",
                "NotHeldAccount");
        invalidField(
                api.post(path, capture(1_000L, List.of(to(merchant, 500), to(merchant, 500))), Keys.fresh()),
                "#/destinations/1/accountId",
                "Unique");
        invalidField(api.post(path, capture(1_000L, List.of()), Keys.fresh()), "#/destinations", "Size");
        invalidField(api.post(path, capture(1_000L, hundred), Keys.fresh()), "#/destinations", "Size");
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        assertThat(api.get("/api/v1/holds/" + hold).expect(200).string("/status"))
                .isEqualTo("active");
    }

    /**
     * The list combines its filters (account and status), pages newest first by cursor without repeating or missing a
     * hold, and refuses a status, a limit, a cursor or an account it cannot read.
     */
    @Test
    void theHoldListFiltersByAccountAndStatusPagesNewestFirstAndRefusesWhatItDoesNotKnow() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet first = organization.wallet("customer");
        TestOrg.Wallet second = organization.wallet("customer");
        UUID merchant = organization.wallet("merchant").accountId();
        organization.fund(first, 100_000);
        organization.fund(second, 100_000);
        UUID captured = placeHold(api, first.accountId(), 1_000, "Synthetic hold, captured", ONE_HOUR);
        UUID released = placeHold(api, first.accountId(), 2_000, "Synthetic hold, released", ONE_HOUR);
        UUID active = placeHold(api, first.accountId(), 3_000, "Synthetic hold, active", ONE_HOUR);
        UUID other = placeHold(api, second.accountId(), 4_000, "Synthetic hold on another wallet", ONE_HOUR);
        api.post("/api/v1/holds/" + captured + "/capture", capture(null, List.of(to(merchant, 1_000))), Keys.fresh())
                .expect(200);
        api.post("/api/v1/holds/" + released + "/release", null).expect(200);
        String onFirst = "?accountId=" + first.accountId();
        List<UUID> listed = holdIds(api, onFirst);
        assertThat(listed).containsExactlyInAnyOrder(captured, released, active);
        assertThat(listed).as("newest first").isSortedAccordingTo(Comparator.<UUID>reverseOrder());
        assertThat(holdIds(api, onFirst + "&status=active")).containsExactly(active);
        assertThat(holdIds(api, "?status=active")).containsExactlyInAnyOrder(active, other);
        assertThat(holdIds(api, "?status=captured")).containsExactly(captured);
        assertThat(holdIds(api, "?status=released")).containsExactly(released);
        assertThat(holdIds(api, "?status=expired")).isEmpty();
        JsonNode page =
                api.get("/api/v1/holds" + onFirst + "&limit=2").expect(200).json();
        List<UUID> paged = ids(page);
        assertThat(paged).hasSize(2);
        String cursor = text(page, "/nextCursor");
        assertThat(cursor).as("a cursor after a full page").isNotNull();
        JsonNode last = api.get("/api/v1/holds" + onFirst + "&limit=2&cursor="
                        + URLEncoder.encode(cursor, StandardCharsets.UTF_8))
                .expect(200)
                .json();
        assertThat(text(last, "/nextCursor")).as("none after the last page").isNull();
        paged.addAll(ids(last));
        assertThat(paged)
                .as("each hold of the account once, newest first across the pages")
                .containsExactlyInAnyOrder(captured, released, active)
                .isSortedAccordingTo(Comparator.<UUID>reverseOrder());
        refusedParameter(api.get("/api/v1/holds?status=frozen"), "status");
        refusedParameter(api.get("/api/v1/holds?limit=0"), "limit");
        refusedParameter(api.get("/api/v1/holds?limit=201"), "limit");
        refusedParameter(api.get("/api/v1/holds?cursor=not-a-cursor"), "cursor");
        refusedParameter(api.get("/api/v1/holds?accountId=not-an-identifier"), "accountId");
        Invariants.hold(organization.id);
    }

    @Test
    void aHoldThatExpiredOrWasCapturedIsNotReleasedAndSaysHowItEnded() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        UUID merchant = organization.wallet("merchant").accountId();
        organization.fund(wallet, 10_000);
        UUID expiring = placeHold(api, wallet.accountId(), 4_000, "Synthetic hold left to expire", ONE_MINUTE);
        UUID captured = placeHold(api, wallet.accountId(), 1_000, "Synthetic hold, captured", ONE_HOUR);
        UUID released = placeHold(api, wallet.accountId(), 2_000, "Synthetic hold, released", ONE_HOUR);
        api.post("/api/v1/holds/" + captured + "/capture", capture(null, List.of(to(merchant, 1_000))), Keys.fresh())
                .expect(200);
        api.post("/api/v1/holds/" + released + "/release", null).expect(200);
        TestApplication.CLOCK.advance(Duration.ofSeconds(ONE_MINUTE + 1));
        Jobs.expireHolds();
        assertThat(api.get("/api/v1/holds/" + expiring).expect(200).string("/status"))
                .isEqualTo("expired");
        Footprint before = Footprint.of(organization.id);
        Api.Reply expired = refused(api.post("/api/v1/holds/" + expiring + "/release", null), 409, "hold-not-active");
        assertThat(expired.string("/holdStatus")).isEqualTo("expired");
        assertThat(expired.string("/holdId")).isEqualTo(expiring.toString());
        Api.Reply spent = refused(api.post("/api/v1/holds/" + captured + "/release", null), 409, "hold-not-active");
        assertThat(spent.string("/holdStatus")).isEqualTo("captured");
        assertThat(api.post("/api/v1/holds/" + released + "/release", null)
                        .expect(200)
                        .string("/status"))
                .as("a released hold is answered as it is")
                .isEqualTo("released");
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        assertThat(balance(api, wallet.accountId())).isEqualTo(List.of(9_000L, 0L, 9_000L));
        Invariants.hold(organization.id);
    }

    @Test
    void aCaptureSplitThreeWaysMovesEachPartInOneEntryAndReleasesWhatItDidNotTake() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        UUID shop = organization.wallet("merchant").accountId();
        UUID courier = organization.wallet("merchant").accountId();
        UUID friend = organization.wallet("customer").accountId();
        organization.fund(wallet, 100_000);
        UUID hold = placeHold(api, wallet.accountId(), 10_000, "Synthetic order split three ways", ONE_HOUR);
        Api.Reply captured = api.post(
                        "/api/v1/holds/" + hold + "/capture",
                        capture(9_000L, List.of(to(shop, 5_000), to(courier, 3_000), to(friend, 1_000))),
                        Keys.fresh())
                .expect(200);
        assertThat(captured.string("/status")).isEqualTo("captured");
        assertThat(captured.number("/capturedAmount")).isEqualTo(9_000);
        assertThat(captured.number("/releasedAmount")).isEqualTo(1_000);
        JsonNode entry = api.get("/api/v1/entries/" + captured.string("/captureEntryId"))
                .expect(200)
                .json();
        assertThat(entry.get("kind").asString()).isEqualTo("hold_capture");
        assertThat(entry.at("/origin/type").asString()).isEqualTo("hold");
        assertThat(entry.at("/origin/id").asString()).isEqualTo(hold.toString());
        assertThat(lines(entry))
                .containsExactlyInAnyOrder(
                        "1 " + wallet.accountId() + " debit 9000",
                        "2 " + shop + " credit 5000",
                        "3 " + courier + " credit 3000",
                        "4 " + friend + " credit 1000");
        assertThat(balance(api, wallet.accountId())).isEqualTo(List.of(91_000L, 0L, 91_000L));
        assertThat(balance(api, shop)).isEqualTo(List.of(5_000L, 0L, 5_000L));
        assertThat(balance(api, courier)).isEqualTo(List.of(3_000L, 0L, 3_000L));
        assertThat(balance(api, friend)).isEqualTo(List.of(1_000L, 0L, 1_000L));
        Invariants.hold(organization.id);
    }

    /**
     * The destinations of a capture take its money on the side opposite the held account's: into an asset that may not
     * go negative that is a credit, which lowers it. Below zero the capture is refused as an entry would be, and the
     * hold stays active; down to zero it is taken.
     */
    @Test
    void aCaptureIntoAnAccountThatMayNotGoNegativeIsRefusedWhenItWouldAndTakenWhenItFits() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        organization.fund(wallet, 20_000);
        UUID vault = postingAccount(api, "VAULT", "non_negative");
        UUID hold = placeHold(api, wallet.accountId(), 5_000, "Synthetic hold into a vault", ONE_HOUR);
        String path = "/api/v1/holds/" + hold + "/capture";
        Map<String, Object> intoTheVault = capture(null, List.of(to(vault, 5_000)));
        Footprint before = Footprint.of(organization.id);
        Api.Reply refusal = refused(api.post(path, intoTheVault, Keys.fresh()), 422, "insufficient-funds");
        assertThat(refusal.string("/accountId")).isEqualTo(vault.toString());
        assertThat(refusal.string("/currency")).isEqualTo("COP");
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        assertThat(api.get("/api/v1/holds/" + hold).expect(200).string("/status"))
                .isEqualTo("active");
        assertThat(balance(api, wallet.accountId())).isEqualTo(List.of(20_000L, 5_000L, 15_000L));
        organization.entry(vault, organization.account("capital"), 5_000);
        api.post(path, intoTheVault, Keys.fresh()).expect(200);
        assertThat(balance(api, vault)).as("down to zero, not below").isEqualTo(List.of(0L, 0L, 0L));
        assertThat(balance(api, wallet.accountId())).isEqualTo(List.of(15_000L, 0L, 15_000L));
        Invariants.hold(organization.id);
    }

    @Test
    void aCaptureWithoutADescriptionRecordsItsEntryWithTheHolds() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        UUID merchant = organization.wallet("merchant").accountId();
        organization.fund(wallet, 30_000);
        UUID none = placeHold(api, wallet.accountId(), 1_000, "Synthetic order 1001, set aside", ONE_HOUR);
        UUID blank = placeHold(api, wallet.accountId(), 1_000, "Synthetic order 1002, set aside", ONE_HOUR);
        UUID own = placeHold(api, wallet.accountId(), 1_000, "Synthetic order 1003, set aside", ONE_HOUR);
        assertThat(captureDescription(api, none, merchant, null)).isEqualTo("Synthetic order 1001, set aside");
        assertThat(captureDescription(api, blank, merchant, "   "))
                .as("a blank description is none")
                .isEqualTo("Synthetic order 1002, set aside");
        assertThat(captureDescription(api, own, merchant, "Synthetic order 1003, delivered"))
                .isEqualTo("Synthetic order 1003, delivered");
        Invariants.hold(organization.id);
    }

    @Test
    void aHoldOnAnAccountOfNoWalletNamesNoWalletAndOneOnAWalletNamesIt() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        organization.fund(wallet, 10_000);
        UUID vault = postingAccount(api, "VAULT", "non_negative");
        organization.entry(vault, organization.account("capital"), 10_000);
        Api.Reply onVault = api.post("/api/v1/holds", holdBody(vault, 3_000, "COP", ONE_HOUR), Keys.fresh())
                .expect(201);
        assertThat(onVault.string("/account/id")).isEqualTo(vault.toString());
        assertThat(onVault.string("/account/code")).endsWith(".VAULT");
        assertThat(onVault.string("/account/origin")).isEqualTo("custom");
        assertThat(onVault.string("/account/walletId"))
                .as("an account that is no wallet's")
                .isNull();
        Api.Reply onWallet = api.post(
                        "/api/v1/holds", holdBody(wallet.accountId(), 3_000, "COP", ONE_HOUR), Keys.fresh())
                .expect(201);
        assertThat(onWallet.string("/account/origin")).isEqualTo("wallet");
        assertThat(onWallet.string("/account/walletId")).isEqualTo(wallet.id().toString());
        assertThat(api.get("/api/v1/holds/" + onVault.id()).expect(200).string("/account/walletId"))
                .isNull();
        JsonNode listed =
                api.get("/api/v1/holds?accountId=" + vault).expect(200).at("/items/0");
        assertThat(text(listed, "/id")).isEqualTo(onVault.id().toString());
        assertThat(text(listed, "/account/walletId")).isNull();
        Invariants.hold(organization.id);
    }

    @Test
    void aCaptureSentAgainWithItsKeyIsAnsweredAsTheFirstTimeAndMovesNothingMore() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        UUID merchant = organization.wallet("merchant").accountId();
        organization.fund(wallet, 50_000);
        UUID hold = placeHold(api, wallet.accountId(), 8_000, "Synthetic hold captured twice", ONE_HOUR);
        String path = "/api/v1/holds/" + hold + "/capture";
        String key = Keys.fresh();
        Map<String, Object> body = capture(6_000L, List.of(to(merchant, 6_000)));
        Api.Reply first = api.post(path, body, key).expect(200);
        assertThat(first.replayed()).isFalse();
        Footprint after = Footprint.of(organization.id);
        Api.Reply again = api.post(path, body, key).expect(200);
        assertThat(again.replayed()).isTrue();
        assertThat(again.bytes()).isEqualTo(first.bytes());
        refused(api.post(path, capture(5_000L, List.of(to(merchant, 5_000))), key), 422, "idempotency-key-reused");
        Api.Reply fresh = refused(api.post(path, body, Keys.fresh()), 409, "hold-not-active");
        assertThat(fresh.string("/holdStatus")).isEqualTo("captured");
        assertThat(Footprint.of(organization.id)).isEqualTo(after);
        assertThat(balance(api, merchant)).isEqualTo(List.of(6_000L, 0L, 6_000L));
        assertThat(balance(api, wallet.accountId())).isEqualTo(List.of(44_000L, 0L, 44_000L));
        Invariants.hold(organization.id);
    }

    /**
     * Each group of the chart carries, per currency, what its accounts and subgroups hold: the balance, what holds set
     * aside of it and what is available, wallets included; each posting account carries its own.
     */
    @Test
    void groupsAddUpWhatTheirAccountsHoldAndHaveAvailable() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet customer = organization.wallet("customer");
        TestOrg.Wallet other = organization.wallet("customer");
        TestOrg.Wallet merchant = organization.wallet("merchant");
        UUID capital = organization.account("capital");
        organization.fund(customer, 50_000);
        organization.fund(other, 10_000);
        organization.fund(merchant, 7_000);
        UUID vault = postingAccount(api, "VAULT", "non_negative");
        organization.entry(vault, capital, 30_000);
        placeHold(api, customer.accountId(), 20_000, "Synthetic hold on a customer", ONE_HOUR);
        placeHold(api, merchant.accountId(), 2_000, "Synthetic hold on a merchant", ONE_HOUR);
        placeHold(api, vault, 4_000, "Synthetic hold on a vault", ONE_HOUR);
        JsonNode chart = chart(api);
        assertThat(totalInPesos(chart, "customer_wallets")).isEqualTo(List.of(60_000L, 20_000L, 40_000L));
        assertThat(totalInPesos(chart, "merchant_wallets")).isEqualTo(List.of(7_000L, 2_000L, 5_000L));
        assertThat(totalInPesos(chart, "liabilities"))
                .as("with its groups of wallets")
                .isEqualTo(List.of(67_000L, 22_000L, 45_000L));
        assertThat(totalInPesos(chart, "assets"))
                .as("the payout bank and the vault")
                .isEqualTo(List.of(97_000L, 4_000L, 93_000L));
        assertThat(totalInPesos(chart, "equity")).isEqualTo(List.of(30_000L, 0L, 30_000L));
        assertThat(figures(account(chart, vault).get("balance"))).isEqualTo(List.of(30_000L, 4_000L, 26_000L));
        assertThat(figures(account(chart, capital).get("balance")))
                .as("an account that takes no holds")
                .isEqualTo(List.of(30_000L, 0L, 30_000L));
        Invariants.hold(organization.id);
    }

    // Prices ----------------------------------------------------------------------------------------------------

    @Test
    void aVersionOfAWithholdingRuleTheOrganizationDoesNotHaveIsNotFound() {
        TestOrg organization = TestOrg.create();
        TestOrg other = TestOrg.create();
        Api api = organization.api();
        other.api()
                .post("/api/v1/pricing/agent", agent(AGENT_NIT), Keys.fresh())
                .expect(201);
        UUID foreign = rule(other.api(), "income", "Synthetic withholding of another organization", 1_500);
        Map<String, Object> version = Map.of("name", "Synthetic withholding", "rate", 1_000, "enabled", false);
        JsonNode pricing = prices(api);
        Footprint before = Footprint.of(organization.id);
        for (UUID missing : List.of(UUID.randomUUID(), foreign)) {
            refused(
                    api.post("/api/v1/pricing/withholdings/" + missing + "/versions", version, Keys.fresh()),
                    404,
                    "withholding-rule-not-found");
        }
        assertThat(prices(api)).isEqualTo(pricing);
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        assertThat(prices(other.api()).at("/withholdings/rules/0/versions").size())
                .as("the other's rule as it was")
                .isEqualTo(1);
    }

    @Test
    void anEleventhWithholdingRuleSwitchedOnIsRefusedUntilAnotherIsSwitchedOff() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        api.post("/api/v1/pricing/agent", agent(AGENT_NIT), Keys.fresh()).expect(201);
        List<UUID> rules = new ArrayList<>();
        for (int number = 1; number <= 10; number++) {
            rules.add(rule(api, "ica", "Synthetic withholding " + number, 1_000));
        }
        Map<String, Object> eleventh =
                new HashMap<>(Map.of("tax", "ica", "name", "Synthetic withholding 11", "rate", 1_000));
        JsonNode pricing = prices(api);
        Footprint before = Footprint.of(organization.id);
        Api.Reply refusal = refused(
                api.post("/api/v1/pricing/withholdings", eleventh, Keys.fresh()), 422, "too-many-withholding-rules");
        assertThat(refusal.number("/maximum")).isEqualTo(10);
        assertThat(refusal.string("/pointer")).isEqualTo("#/enabled");
        assertThat(prices(api)).isEqualTo(pricing);
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        eleventh.put("enabled", false);
        Api.Reply off =
                api.post("/api/v1/pricing/withholdings", eleventh, Keys.fresh()).expect(201);
        assertThat(off.at("/current/enabled").asBoolean())
                .as("an eleventh rule switched off is kept")
                .isFalse();
        String versions = "/api/v1/pricing/withholdings/" + off.id() + "/versions";
        Map<String, Object> on = Map.of("name", "Synthetic withholding 11", "rate", 1_000, "enabled", true);
        refused(api.post(versions, on, Keys.fresh()), 422, "too-many-withholding-rules");
        api.post(
                        "/api/v1/pricing/withholdings/" + rules.getFirst() + "/versions",
                        Map.of("name", "Synthetic withholding 1", "rate", 1_000, "enabled", false),
                        Keys.fresh())
                .expect(201);
        api.post(versions, on, Keys.fresh()).expect(201);
        JsonNode withholdings = prices(api).at("/withholdings");
        assertThat(withholdings.get("enabledCount").asInt()).isEqualTo(10);
        assertThat(withholdings.get("maxEnabled").asInt()).isEqualTo(10);
        assertThat(withholdings.get("rules").size()).isEqualTo(11);
    }

    @Test
    void aReleaseDelayIsZeroOrFromAMinuteToThirtyDays() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String exception = "/api/v1/wallets/" + organization.wallet("merchant").id() + "/pricing";
        JsonNode pricing = prices(api);
        JsonNode merchant = api.get(exception).expect(200).json();
        Footprint before = Footprint.of(organization.id);
        for (long seconds : new long[] {1, ONE_MINUTE - 1, THIRTY_DAYS + 1, -1}) {
            Api.Reply refusal = refused(
                    api.post("/api/v1/pricing/release", Map.of("delaySeconds", seconds), Keys.fresh()),
                    422,
                    "release-delay-out-of-range");
            assertThat(refusal.number("/minimum")).as(seconds + " seconds").isEqualTo(ONE_MINUTE);
            assertThat(refusal.number("/maximum")).isEqualTo(THIRTY_DAYS);
            assertThat(refusal.string("/pointer")).isEqualTo("#/delaySeconds");
        }
        refused(
                api.post(exception + "/release", Map.of("delaySeconds", 30), Keys.fresh()),
                422,
                "release-delay-out-of-range");
        assertThat(prices(api)).isEqualTo(pricing);
        assertThat(api.get(exception).expect(200).json()).isEqualTo(merchant);
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        for (long seconds : new long[] {0, ONE_MINUTE, THIRTY_DAYS}) {
            assertThat(api.post("/api/v1/pricing/release", Map.of("delaySeconds", seconds), Keys.fresh())
                            .expect(201)
                            .number("/delaySeconds"))
                    .isEqualTo(seconds);
        }
        assertThat(api.post(exception + "/release", Map.of("delaySeconds", ONE_MINUTE), Keys.fresh())
                        .expect(201)
                        .number("/delaySeconds"))
                .isEqualTo(ONE_MINUTE);
        assertThat(prices(api).at("/release/versions").size()).isEqualTo(3);
    }

    @Test
    void exceptionsAndSummariesAreForMerchantsWalletsOnly() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet customer = organization.wallet("customer");
        String wallet = "/api/v1/wallets/" + customer.id();
        int year =
                LocalDate.ofInstant(TestApplication.CLOCK.instant(), COLOMBIA).getYear();
        JsonNode pricing = prices(api);
        Footprint before = Footprint.of(organization.id);
        List<Api.Reply> refusals = List.of(
                api.post(wallet + "/pricing/fee", fee(900, 0L, null, null), Keys.fresh()),
                api.post(wallet + "/pricing/release", Map.of("delaySeconds", ONE_HOUR), Keys.fresh()),
                api.get(wallet + "/pricing"),
                api.get("/api/v1/reports/withholding-summary?walletId=" + customer.id() + "&year=" + year));
        for (Api.Reply refusal : refusals) {
            refused(refusal, 422, "wallet-not-a-merchant");
            assertThat(refusal.string("/walletId")).isEqualTo(customer.id().toString());
        }
        refused(
                api.post(
                        "/api/v1/wallets/" + UUID.randomUUID() + "/pricing/fee",
                        fee(900, 0L, null, null),
                        Keys.fresh()),
                404,
                "wallet-not-found");
        assertThat(prices(api)).isEqualTo(pricing);
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
    }

    /** The agent's NIT is refused with a wrong check digit or without the shape of a NIT, and nothing is kept. */
    @Test
    void theAgentsNitNeedsTheShapeOfANitAndItsCheckDigit() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        JsonNode pricing = prices(api);
        Footprint before = Footprint.of(organization.id);
        Api.Reply digit =
                refused(api.post("/api/v1/pricing/agent", agent("999000111-5"), Keys.fresh()), 422, "document-invalid");
        assertThat(digit.string("/reason")).isEqualTo("check_digit");
        assertThat(digit.string("/documentType")).isEqualTo("nit");
        assertThat(digit.string("/pointer")).isEqualTo("#/nit");
        for (String nit : List.of("12-3", "NIT-ABCDE-1", "9990001114567890123")) {
            Api.Reply shape =
                    refused(api.post("/api/v1/pricing/agent", agent(nit), Keys.fresh()), 422, "document-invalid");
            assertThat(shape.string("/reason")).as(nit).isEqualTo("format");
            assertThat(shape.string("/pointer")).isEqualTo("#/nit");
        }
        assertThat(prices(api)).isEqualTo(pricing);
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
        refused(
                api.post(
                        "/api/v1/pricing/withholdings",
                        Map.of("tax", "income", "name", "Synthetic withholding", "rate", 1_500),
                        Keys.fresh()),
                422,
                "withholding-agent-required");
        assertThat(api.post("/api/v1/pricing/agent", agent("999.000.111 4"), Keys.fresh())
                        .expect(201)
                        .string("/nit"))
                .as("dots and spaces left out, the hyphen put")
                .isEqualTo(AGENT_NIT);
    }

    @Test
    void aPriceOutOfItsRangesOrWithoutARateOrAFixedPartIsAnInvalidRequest() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String exception = "/api/v1/wallets/" + organization.wallet("merchant").id() + "/pricing";
        String fees = "/api/v1/pricing/fee";
        String rules = "/api/v1/pricing/withholdings";
        JsonNode pricing = prices(api);
        Footprint before = Footprint.of(organization.id);
        invalidField(api.post(fees, fee(100_001, 0L, null, null), Keys.fresh()), "#/rate", "Max");
        invalidField(api.post(fees, fee(-1, 0L, null, null), Keys.fresh()), "#/rate", "Min");
        invalidField(api.post(fees, fee(1_000, TOO_LARGE, null, null), Keys.fresh()), "#/fixedAmount", "Max");
        invalidField(api.post(fees, fee(1_000, 0L, -1L, null), Keys.fresh()), "#/minimumAmount", "Min");
        invalidField(
                api.post(fees, fee(1_000, 0L, 5_000L, 4_999L), Keys.fresh()), "#/minimumAmount", "NotAboveMaximum");
        invalidField(api.post(fees, fee(null, 0L, null, null), Keys.fresh()), "#/rate", "NotNull");
        invalidField(api.post(fees, fee(1_000, null, null, null), Keys.fresh()), "#/fixedAmount", "NotNull");
        Api.Reply neither = refused(api.post(fees, Map.of(), Keys.fresh()), 400, "invalid-request");
        assertThat(pointers(neither)).containsExactly("#/rate", "#/fixedAmount");
        invalidField(
                api.post(exception + "/fee", fee(900, null, null, null), Keys.fresh()), "#/fixedAmount", "NotNull");
        invalidField(api.post("/api/v1/pricing/vat", Map.of("rate", 100_001), Keys.fresh()), "#/rate", "Max");
        invalidField(api.post("/api/v1/pricing/vat", Map.of(), Keys.fresh()), "#/rate", "NotNull");
        invalidField(
                api.post(rules, Map.of("tax", "income", "name", "Synthetic withholding", "rate", 0), Keys.fresh()),
                "#/rate",
                "Min");
        invalidField(
                api.post(
                        rules, Map.of("tax", "income", "name", "Synthetic withholding", "rate", 100_001), Keys.fresh()),
                "#/rate",
                "Max");
        invalidField(api.post("/api/v1/pricing/release", Map.of(), Keys.fresh()), "#/delaySeconds", "NotNull");
        invalidField(
                api.post("/api/v1/pricing/release", Map.of("enabled", false), Keys.fresh()), "#/enabled", "AssertTrue");
        assertThat(prices(api)).isEqualTo(pricing);
        assertThat(Footprint.of(organization.id)).isEqualTo(before);
    }

    @Test
    void anEndedFeeChargesNothingAndAnEndedExceptionSendsTheMerchantBackToTheDefault() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet excepted = organization.wallet("merchant");
        TestOrg.Wallet usual = organization.wallet("merchant");
        String exceptedKey = Scenario.mobileKey(api, excepted);
        String usualKey = Scenario.mobileKey(api, usual);
        String exception = "/api/v1/wallets/" + excepted.id() + "/pricing";
        api.post("/api/v1/pricing/fee", fee(2_000, 0L, null, null), Keys.fresh())
                .expect(201);
        api.post(exception + "/fee", fee(500, 0L, null, null), Keys.fresh()).expect(201);
        assertThat(charge(payment(api, exceptedKey, 100_000), "fee")
                        .get("amount")
                        .asLong())
                .isEqualTo(500);
        assertThat(charge(payment(api, usualKey, 100_000), "fee").get("amount").asLong())
                .isEqualTo(2_000);
        Api.Reply ended = api.post(exception + "/fee", Map.of("enabled", false), Keys.fresh())
                .expect(201);
        assertThat(ended.at("/enabled").asBoolean()).isFalse();
        assertThat(ended.string("/walletId")).isEqualTo(excepted.id().toString());
        assertThat(ended.string("/rate")).isNull();
        JsonNode merchant = api.get(exception).expect(200).json();
        assertThat(merchant.at("/fee/effective/source").asString()).isEqualTo("organization");
        assertThat(merchant.at("/fee/effective/tariff/rate").asInt()).isEqualTo(2_000);
        assertThat(merchant.at("/fee/exception/versions").size()).isEqualTo(2);
        assertThat(charge(payment(api, exceptedKey, 100_000), "fee")
                        .get("amount")
                        .asLong())
                .as("back to the default")
                .isEqualTo(2_000);
        Api.Reply noFee = api.post("/api/v1/pricing/fee", Map.of("enabled", false), Keys.fresh())
                .expect(201);
        assertThat(noFee.at("/enabled").asBoolean()).isFalse();
        assertThat(noFee.string("/walletId")).isNull();
        JsonNode pricing = prices(api);
        assertThat(pricing.at("/fee/current/enabled").asBoolean()).isFalse();
        assertThat(pricing.at("/fee/versions").size()).isEqualTo(2);
        assertThat(api.get(exception).expect(200).string("/fee/effective/source"))
                .isEqualTo("none");
        for (String key : List.of(exceptedKey, usualKey)) {
            JsonNode free = payment(api, key, 100_000);
            assertThat(free.at("/charges/items"))
                    .as("no fee, and no VAT without one")
                    .isEmpty();
            assertThat(free.at("/charges/net").asLong()).isEqualTo(100_000);
        }
        Invariants.hold(organization.id);
    }

    @Test
    void aRuleSwitchedOffWithholdsNothingFromTheNextPayments() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String key = Scenario.mobileKey(api, organization.wallet("merchant"));
        api.post("/api/v1/pricing/agent", agent(AGENT_NIT), Keys.fresh()).expect(201);
        UUID ruleId = rule(api, "income", "Income tax withholding (example)", 1_500);
        assertThat(charges(payment(api, key, 100_000))).containsExactly("withholding 1500 1500 1500");
        Api.Reply off = api.post(
                        "/api/v1/pricing/withholdings/" + ruleId + "/versions",
                        Map.of("name", "Income tax withholding (example)", "rate", 1_500, "enabled", false),
                        Keys.fresh())
                .expect(201);
        assertThat(off.at("/current/enabled").asBoolean()).isFalse();
        assertThat(off.at("/versions").size()).isEqualTo(2);
        JsonNode withholdings = prices(api).at("/withholdings");
        assertThat(withholdings.get("enabledCount").asInt()).isZero();
        assertThat(withholdings.get("enabledRate").asInt()).isZero();
        assertThat(withholdings.get("rules").size())
                .as("a rule switched off is kept")
                .isEqualTo(1);
        JsonNode after = payment(api, key, 100_000);
        assertThat(charges(after)).isEmpty();
        assertThat(after.at("/charges/net").asLong()).isEqualTo(100_000);
        Invariants.hold(organization.id);
    }

    @Test
    void aFeeIsRaisedToItsMinimumAndCutToItsMaximumBeforeItsVat() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String key = Scenario.mobileKey(api, organization.wallet("merchant"));
        api.post("/api/v1/pricing/fee", fee(1_000, 0L, 5_000L, 20_000L), Keys.fresh())
                .expect(201);
        api.post("/api/v1/pricing/vat", Map.of("rate", 19_000), Keys.fresh()).expect(201);
        JsonNode small = payment(api, key, 100_000);
        assertThat(charges(small))
                .as("1 % is 1000, raised to the minimum")
                .containsExactly("fee 1000 5000 5000", "vat 19000 950 950");
        JsonNode bounded = charge(small, "fee");
        assertThat(bounded.get("base").asLong()).isEqualTo(100_000);
        assertThat(bounded.get("fixedAmount").asLong()).isZero();
        assertThat(bounded.get("minimumAmount").asLong()).isEqualTo(5_000);
        assertThat(bounded.get("maximumAmount").asLong()).isEqualTo(20_000);
        assertThat(small.at("/charges/net").asLong()).isEqualTo(94_050);
        JsonNode large = payment(api, key, 10_000_000);
        assertThat(charges(large))
                .as("1 % is 100000, cut to the maximum")
                .containsExactly("fee 1000 20000 20000", "vat 19000 3800 3800");
        assertThat(large.at("/charges/net").asLong()).isEqualTo(9_976_200);
        assertThat(charges(payment(api, key, 1_000_000)))
                .as("within the bounds")
                .containsExactly("fee 1000 10000 10000", "vat 19000 1900 1900");
        Invariants.hold(organization.id);
    }

    /**
     * On a payment of three centavos, rules of 20 %, 50 % and 30 % give 1, 2 and 1 after rounding: more than the
     * payment. They are taken in the order their rules were created, so the last one is cut to nothing, and a
     * charge of nothing leaves no line in the payment's entry.
     */
    @Test
    void withholdingsThatAloneDoNotFitAreTakenInTheOrderTheirRulesWereCreated() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String key = Scenario.mobileKey(api, organization.wallet("merchant"));
        api.post("/api/v1/pricing/agent", agent(AGENT_NIT), Keys.fresh()).expect(201);
        UUID first = rule(api, "ica", "Synthetic withholding at 20 %", 20_000);
        UUID second = rule(api, "vat", "Synthetic withholding at 50 %", 50_000);
        UUID third = rule(api, "income", "Synthetic withholding at 30 %", 30_000);
        JsonNode payment = payment(api, key, 3);
        assertThat(charges(payment))
                .containsExactly("withholding 20000 1 1", "withholding 50000 2 2", "withholding 30000 1 0");
        List<String> rules = new ArrayList<>();
        payment.at("/charges/items")
                .forEach(item -> rules.add(item.get("ruleId").asString()));
        assertThat(rules).containsExactly(first.toString(), second.toString(), third.toString());
        assertThat(payment.at("/charges/net").asLong()).isZero();
        assertThat(payment.at("/charges/charged").asLong()).isEqualTo(3);
        JsonNode entry = api.get("/api/v1/entries/" + payment.get("entryId").asString())
                .expect(200)
                .json();
        assertThat(entry.get("lines").size())
                .as("the payment's two lines and two per charge that is not nothing")
                .isEqualTo(6);
        Invariants.hold(organization.id);
    }

    @Test
    void aPriceChangeSentAgainWithItsKeyIsAnsweredAgainAndAddsNoVersion() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String exception = "/api/v1/wallets/" + organization.wallet("merchant").id() + "/pricing";
        Footprint before = Footprint.of(organization.id);
        sentTwice(api, "/api/v1/pricing/agent", agent(AGENT_NIT));
        sentTwice(api, "/api/v1/pricing/fee", fee(1_200, 30_000L, null, null));
        sentTwice(api, "/api/v1/pricing/vat", Map.of("rate", 19_000));
        sentTwice(api, "/api/v1/pricing/release", Map.of("delaySeconds", ONE_DAY));
        UUID ruleId = sentTwice(
                        api,
                        "/api/v1/pricing/withholdings",
                        Map.of("tax", "income", "name", "Income tax withholding (example)", "rate", 1_500))
                .id();
        sentTwice(
                api,
                "/api/v1/pricing/withholdings/" + ruleId + "/versions",
                Map.of("name", "Income tax withholding (example)", "rate", 1_100, "enabled", true));
        sentTwice(api, exception + "/fee", fee(900, 0L, null, null));
        sentTwice(api, exception + "/release", Map.of("delaySeconds", ONE_HOUR));
        assertThat(Footprint.of(organization.id).keys() - before.keys())
                .as("one key per change")
                .isEqualTo(8);
        JsonNode pricing = prices(api);
        for (String history : List.of(
                "/fee/versions", "/vat/versions", "/release/versions", "/agent/versions", "/withholdings/rules")) {
            assertThat(pricing.at(history).size()).as(history).isEqualTo(1);
        }
        assertThat(pricing.at("/withholdings/rules/0/versions").size()).isEqualTo(2);
        JsonNode merchant = api.get(exception).expect(200).json();
        assertThat(merchant.at("/fee/exception/versions").size()).isEqualTo(1);
        assertThat(merchant.at("/release/exception/versions").size()).isEqualTo(1);
        String key = Keys.fresh();
        api.post("/api/v1/pricing/vat", Map.of("rate", 16_000), key).expect(201);
        refused(api.post("/api/v1/pricing/vat", Map.of("rate", 5_000), key), 422, "idempotency-key-reused");
        JsonNode vat = prices(api).at("/vat");
        assertThat(vat.at("/current/rate").asInt()).isEqualTo(16_000);
        assertThat(vat.get("versions").size()).isEqualTo(2);
    }

    @Test
    void aYearWithoutPaymentsHasAnEmptySummaryAndAYearOutOfRangeIsRefused() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet merchant = organization.wallet("merchant");
        api.put("/api/v1/wallets/" + merchant.id() + "/holder/document", Map.of("type", "nit", "number", "999000222-3"))
                .expect(200);
        api.post("/api/v1/pricing/agent", agent(AGENT_NIT), Keys.fresh()).expect(201);
        String summary = "/api/v1/reports/withholding-summary?walletId=" + merchant.id();
        int year =
                LocalDate.ofInstant(TestApplication.CLOCK.instant(), COLOMBIA).getYear();
        for (int empty : List.of(year, 2000)) {
            JsonNode answer = api.get(summary + "&year=" + empty).expect(200).json();
            assertThat(answer.get("year").asInt()).isEqualTo(empty);
            assertThat(answer.get("payments").asLong())
                    .as("payments of " + empty)
                    .isZero();
            assertThat(answer.get("totalBase").asLong()).isZero();
            assertThat(answer.get("totalWithheld").asLong()).isZero();
            assertThat(answer.get("lines")).isEmpty();
            assertThat(answer.at("/agent/nit").asString()).isEqualTo(AGENT_NIT);
            assertThat(answer.at("/merchant/document/number").asString()).isEqualTo("999000222-3");
        }
        for (String outOfRange : List.of("1999", "10000", "-1", "twenty")) {
            refusedParameter(api.get(summary + "&year=" + outOfRange), "year");
        }
        refusedParameter(api.get(summary), "year");
    }

    /**
     * A merchant's own release delay, instead of the organization's, sets when the net of its payments becomes
     * available: its release hold lasts that long. Ended, the default applies again; at zero, nothing is set apart.
     */
    @Test
    void aMerchantsReleaseExceptionDecidesWhenItsPaymentsBecomeAvailable() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet excepted = organization.wallet("merchant");
        TestOrg.Wallet usual = organization.wallet("merchant");
        String exceptedKey = Scenario.mobileKey(api, excepted);
        String usualKey = Scenario.mobileKey(api, usual);
        String exception = "/api/v1/wallets/" + excepted.id() + "/pricing";
        api.post("/api/v1/pricing/release", Map.of("delaySeconds", ONE_DAY), Keys.fresh())
                .expect(201);
        api.post(exception + "/release", Map.of("delaySeconds", ONE_HOUR), Keys.fresh())
                .expect(201);
        JsonNode merchant = api.get(exception).expect(200).json();
        assertThat(merchant.at("/release/effective/source").asString()).isEqualTo("merchant");
        assertThat(merchant.at("/release/effective/delay/delaySeconds").asLong())
                .isEqualTo(ONE_HOUR);
        assertThat(api.get("/api/v1/wallets/" + usual.id() + "/pricing")
                        .expect(200)
                        .string("/release/effective/source"))
                .isEqualTo("organization");
        assertReleasedAfter(api, payment(api, exceptedKey, 100_000), ONE_HOUR);
        assertReleasedAfter(api, payment(api, usualKey, 100_000), ONE_DAY);
        TestApplication.CLOCK.advance(Duration.ofSeconds(ONE_HOUR + 1));
        Jobs.expireHolds();
        assertThat(balance(api, excepted.accountId()))
                .as("available after its own hour")
                .isEqualTo(List.of(100_000L, 0L, 100_000L));
        assertThat(balance(api, usual.accountId()))
                .as("still apart for the default day")
                .isEqualTo(List.of(100_000L, 100_000L, 0L));
        Api.Reply ended = api.post(exception + "/release", Map.of("enabled", false), Keys.fresh())
                .expect(201);
        assertThat(ended.at("/enabled").asBoolean()).isFalse();
        assertThat(api.get(exception).expect(200).string("/release/effective/source"))
                .isEqualTo("organization");
        assertReleasedAfter(api, payment(api, exceptedKey, 50_000), ONE_DAY);
        api.post(exception + "/release", Map.of("delaySeconds", 0), Keys.fresh())
                .expect(201);
        JsonNode atOnce = payment(api, exceptedKey, 25_000);
        assertThat(atOnce.at("/charges/releaseDelaySeconds").asLong()).isZero();
        assertThat(text(atOnce, "/releaseHoldId")).as("nothing set apart").isNull();
        assertThat(Instant.parse(atOnce.get("availableAt").asString()))
                .isEqualTo(Instant.parse(atOnce.at("/charges/creditedAt").asString()));
        Invariants.hold(organization.id);
    }

    // Helpers ---------------------------------------------------------------------------------------------------

    /** The answer, after checking its status and its problem type; the messages carry its body. */
    private static Api.Reply refused(Api.Reply reply, int status, String problem) {
        assertThat(reply.status()).as(reply.text()).isEqualTo(status);
        assertThat(reply.problem()).as(reply.text()).isEqualTo(problem);
        return reply;
    }

    /** An invalid-request whose one error is that constraint on that field. */
    private static void invalidField(Api.Reply reply, String pointer, String code) {
        refused(reply, 400, "invalid-request");
        assertThat(pointers(reply)).as(reply.text()).containsExactly(pointer);
        assertThat(reply.string("/errors/0/code")).as(reply.text()).isEqualTo(code);
    }

    private static List<String> pointers(Api.Reply reply) {
        List<String> pointers = new ArrayList<>();
        reply.at("/errors").forEach(error -> pointers.add(error.get("pointer").asString()));
        return pointers;
    }

    private static void refusedParameter(Api.Reply reply, String parameter) {
        refused(reply, 400, "invalid-parameter");
        assertThat(reply.string("/parameter")).as(reply.text()).isEqualTo(parameter);
    }

    private static void takesNoHolds(Api api, UUID accountId, String reason) {
        Api.Reply refusal = refused(
                api.post("/api/v1/holds", holdBody(accountId, 1_000, "COP", ONE_HOUR), Keys.fresh()),
                422,
                "account-takes-no-holds");
        assertThat(refusal.string("/reason")).as(refusal.text()).isEqualTo(reason);
        assertThat(refusal.string("/accountId")).isEqualTo(accountId.toString());
        assertThat(refusal.string("/pointer")).isEqualTo("#/accountId");
    }

    /** A hold's body; without {@code expiresIn} when it is null. */
    private static Map<String, Object> holdBody(UUID accountId, long amount, String currency, Long expiresIn) {
        Map<String, Object> body = new HashMap<>();
        body.put("accountId", accountId);
        body.put("amount", amount);
        body.put("currency", currency);
        body.put("description", "Synthetic hold");
        if (expiresIn != null) {
            body.put("expiresIn", expiresIn);
        }
        return body;
    }

    private static UUID placeHold(Api api, UUID accountId, long amount, String description, Long expiresIn) {
        Map<String, Object> body = holdBody(accountId, amount, "COP", expiresIn);
        body.put("description", description);
        return api.post("/api/v1/holds", body, Keys.fresh()).expect(201).id();
    }

    /** How long a hold placed with that expiresIn lasts, from when it was placed to its expiry. */
    private static Duration lifetime(Api api, UUID accountId, Long expiresIn) {
        Api.Reply placed = api.post("/api/v1/holds", holdBody(accountId, 1_000, "COP", expiresIn), Keys.fresh())
                .expect(201);
        return Duration.between(Instant.parse(placed.string("/createdAt")), Instant.parse(placed.string("/expiresAt")));
    }

    /** A capture's body: all of the hold when the amount is null. */
    private static Map<String, Object> capture(Long amount, List<Map<String, Object>> destinations) {
        Map<String, Object> body = new HashMap<>();
        if (amount != null) {
            body.put("amount", amount);
        }
        body.put("destinations", destinations);
        return body;
    }

    private static Map<String, Object> to(UUID accountId, long amount) {
        return Map.of("accountId", accountId, "amount", amount);
    }

    /** Captures all of a hold of 1000 into the account, with that description (none when null); its entry's. */
    private static String captureDescription(Api api, UUID hold, UUID into, String description) {
        Map<String, Object> body = capture(null, List.of(to(into, 1_000)));
        if (description != null) {
            body.put("description", description);
        }
        Api.Reply captured = api.post("/api/v1/holds/" + hold + "/capture", body, Keys.fresh())
                .expect(200);
        return api.get("/api/v1/entries/" + captured.string("/captureEntryId"))
                .expect(200)
                .string("/description");
    }

    /** Each line of an entry as "number account side amount". */
    private static List<String> lines(JsonNode entry) {
        List<String> lines = new ArrayList<>();
        for (JsonNode line : entry.get("lines")) {
            lines.add(line.get("number").asInt() + " " + line.at("/account/id").asString() + " "
                    + line.get("side").asString() + " " + line.get("amount").asLong());
        }
        return lines;
    }

    /** A balance's figures, or a group's total: the balance, what is held of it and what is available. */
    private static List<Long> figures(JsonNode balance) {
        return List.of(
                balance.get("balance").asLong(),
                balance.get("held").asLong(),
                balance.get("available").asLong());
    }

    private static List<Long> balance(Api api, UUID accountId) {
        return figures(api.get("/api/v1/accounts/" + accountId).expect(200).at("/balance"));
    }

    /** The organization's chart of accounts, wallets left out, with balances and group totals. */
    private static JsonNode chart(Api api) {
        return api.get("/api/v1/accounts").expect(200).at("/items");
    }

    private static JsonNode group(JsonNode chart, String purpose) {
        for (JsonNode account : chart) {
            if ("group".equals(account.path("kind").asString(null))
                    && purpose.equals(account.path("purpose").asString(null))) {
                return account;
            }
        }
        throw new AssertionError("The chart has no group of purpose " + purpose);
    }

    private static JsonNode account(JsonNode chart, UUID accountId) {
        for (JsonNode account : chart) {
            if (accountId.toString().equals(account.path("id").asString(null))) {
                return account;
            }
        }
        throw new AssertionError("The chart has no account " + accountId);
    }

    private static List<Long> totalInPesos(JsonNode chart, String purpose) {
        for (JsonNode total : group(chart, purpose).get("totals")) {
            if ("COP".equals(total.path("currency").asString(null))) {
                return figures(total);
            }
        }
        throw new AssertionError("The group of purpose " + purpose + " has no total in COP");
    }

    /** A posting account of the organization's own in COP, under the assets group, with that balance constraint. */
    private static UUID postingAccount(Api api, String segment, String constraint) {
        JsonNode assets = group(chart(api), "assets");
        Map<String, Object> body = new HashMap<>();
        body.put("parentId", assets.get("id").asString());
        body.put("code", assets.get("code").asString() + "." + segment);
        body.put("name", "Synthetic account " + segment);
        body.put("kind", "posting");
        body.put("currency", "COP");
        body.put("balanceConstraint", constraint);
        return api.post("/api/v1/accounts", body, Keys.fresh()).expect(201).id();
    }

    private static List<UUID> holdIds(Api api, String query) {
        return ids(api.get("/api/v1/holds" + query).expect(200).json());
    }

    private static List<UUID> ids(JsonNode page) {
        List<UUID> ids = new ArrayList<>();
        for (JsonNode item : page.get("items")) {
            ids.add(UUID.fromString(item.get("id").asString()));
        }
        return ids;
    }

    /** The text at that pointer, or null when it is absent or null. */
    private static String text(JsonNode node, String pointer) {
        JsonNode found = node.at(pointer);
        return found.isMissingNode() || found.isNull() ? null : found.asString();
    }

    /** Every price of the organization as the API shows it, to compare before and after a refused change. */
    private static JsonNode prices(Api api) {
        return api.get("/api/v1/pricing").expect(200).json();
    }

    private static Map<String, Object> agent(String nit) {
        return Map.of(
                "legalName",
                "Synthetic agent SAS",
                "nit",
                nit,
                "address",
                "Calle 10 # 00-00 (synthetic)",
                "city",
                "Medellín");
    }

    /** A fee's body; a part that is null is left out. */
    private static Map<String, Object> fee(Integer rate, Long fixedAmount, Long minimumAmount, Long maximumAmount) {
        Map<String, Object> body = new HashMap<>();
        if (rate != null) {
            body.put("rate", rate);
        }
        if (fixedAmount != null) {
            body.put("fixedAmount", fixedAmount);
        }
        if (minimumAmount != null) {
            body.put("minimumAmount", minimumAmount);
        }
        if (maximumAmount != null) {
            body.put("maximumAmount", maximumAmount);
        }
        return body;
    }

    /** A new withholding rule, switched on; answers its identifier. */
    private static UUID rule(Api api, String tax, String name, int rate) {
        return api.post("/api/v1/pricing/withholdings", Map.of("tax", tax, "name", name, "rate", rate), Keys.fresh())
                .expect(201)
                .id();
    }

    /** A completed payment of that amount to the key, as the API shows it. */
    private static JsonNode payment(Api api, String key, long amount) {
        return api.get("/api/v1/payments/" + Scenario.pay(api, key, amount))
                .expect(200)
                .json();
    }

    /** Each charge of a payment as "concept rate calculated charged", in the order they were written. */
    private static List<String> charges(JsonNode payment) {
        List<String> charges = new ArrayList<>();
        for (JsonNode charge : payment.at("/charges/items")) {
            charges.add(
                    charge.get("concept").asString() + " " + charge.get("rate").asLong() + " "
                            + charge.get("calculatedAmount").asLong() + " "
                            + charge.get("amount").asLong());
        }
        return charges;
    }

    private static JsonNode charge(JsonNode payment, String concept) {
        for (JsonNode charge : payment.at("/charges/items")) {
            if (concept.equals(charge.path("concept").asString(null))) {
                return charge;
            }
        }
        throw new AssertionError("The payment paid no " + concept + ": " + payment.get("charges"));
    }

    /** The payment's net stays apart that many seconds: its release hold lasts that long and ends at availableAt. */
    private static void assertReleasedAfter(Api api, JsonNode payment, long seconds) {
        assertThat(payment.at("/charges/releaseDelaySeconds").asLong()).isEqualTo(seconds);
        JsonNode hold = api.get("/api/v1/holds/" + payment.get("releaseHoldId").asString())
                .expect(200)
                .json();
        Instant expires = Instant.parse(hold.get("expiresAt").asString());
        assertThat(Duration.between(Instant.parse(hold.get("createdAt").asString()), expires))
                .isEqualTo(Duration.ofSeconds(seconds));
        assertThat(Instant.parse(payment.get("availableAt").asString())).isEqualTo(expires);
        assertThat(hold.get("amount").asLong())
                .isEqualTo(payment.at("/charges/net").asLong());
        assertThat(hold.at("/origin/type").asString()).isEqualTo("incoming_payment");
    }

    /** Sends the change twice with one key: the second answer is the first one again, marked as replayed. */
    private static Api.Reply sentTwice(Api api, String path, Object body) {
        String key = Keys.fresh();
        Api.Reply first = api.post(path, body, key).expect(201);
        Api.Reply again = api.post(path, body, key).expect(201);
        assertThat(first.replayed()).as(path).isFalse();
        assertThat(again.replayed()).as(path).isTrue();
        assertThat(again.bytes()).as(path).isEqualTo(first.bytes());
        return first;
    }
}
