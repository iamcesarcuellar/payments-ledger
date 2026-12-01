package com.iamcesarcuellar.ledger.tests.concurrency;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.common.invariants.jobs.InvariantJob;
import com.iamcesarcuellar.ledger.identity.Role;
import com.iamcesarcuellar.ledger.payments.KeyType;
import com.iamcesarcuellar.ledger.simulator.bank.BankMessages;
import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Await;
import com.iamcesarcuellar.ledger.testing.Concurrency;
import com.iamcesarcuellar.ledger.testing.Invariants;
import com.iamcesarcuellar.ledger.testing.Jobs;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.Scenario;
import com.iamcesarcuellar.ledger.testing.SettlementDay;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestBank;
import com.iamcesarcuellar.ledger.testing.TestEvents;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import com.iamcesarcuellar.ledger.testing.TestRail;
import com.iamcesarcuellar.ledger.testing.TestRailDesk;
import com.iamcesarcuellar.ledger.testing.TestRun;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * More races on the rows that operations share (ADR 31, 44, 58, 66, 99, 111, 126), one test each. Every round
 * releases its operations behind one gate, then asserts the outcome the code promises and the invariants of the
 * organizations involved: a custom account that may go negative closed while entries post to it and while its
 * deltas are folded; two expiry jobs over the same holds; a hold placed and a capture made while their wallet
 * closes; a release at the instant of the expiry; a key registration retried while the janitor settles it, and one
 * key value asked by two organizations; a wallet closed while the worker credits its payment; a return resolved by
 * its request and by the worker; returns of a payment its release schedule keeps apart, and a return at the instant
 * that schedule ends; payments credited by the worker while the fee changes, and a fee changed while a return undoes
 * the charges; the bank's answers about one batch applied at once, and a wallet closed while its payout is answered;
 * an approval racing the late line that closes its difference; a member removed while their token works; and
 * evaluations of the invariants asked through the API while the worker's job evaluates.
 */
@Tag("concurrency")
class MoreRacesConcurrencyTest {

    /** Past the worker's wait for a lost confirmation (ledger.payments.confirmation-wait: thirty seconds). */
    private static final Duration CONFIRMATION_WAIT = Duration.ofMinutes(1);
    /** Past the worker's wait for the rail's answer to a return (ledger.payments.return-wait: thirty seconds). */
    private static final Duration RETURN_WAIT = Duration.ofSeconds(31);
    /** Past the wait before the janitor settles a half-done key (ledger.payments.key-wait: two minutes). */
    private static final Duration KEY_WAIT = Duration.ofMinutes(2).plusSeconds(1);

    /** A wallet that takes payouts: its holder's document given, and one bank account of its own. */
    private record Payable(TestOrg.Wallet wallet, UUID destination) {}

    @AfterEach
    void resume() {
        TestApplication.CLOCK.resume();
    }

    /**
     * Entries posted to a custom account that may go negative (made under the expenses group) while it is closed:
     * the entries key-share its balance and leave deltas, the closing takes that balance for update and reads the
     * totals with the deltas. Debiting it in one round and crediting it in the next, whichever comes first, it ends
     * one way: closed with nothing in it and every entry refused as account-closed, or open with every entry in it
     * and the closing refused as account-has-balance.
     */
    @Test
    void aCustomAccountClosedWhileEntriesPostToItEndsOneWayOnly() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID expenses = expensesGroup(api);
        UUID bank = organization.account("payout_bank");
        int entries = Concurrency.threads(6, 12);
        for (int round = 1; round <= Concurrency.rounds() * 2; round++) {
            UUID account = customAccount(api, expenses);
            boolean debited = round % 2 == 1;
            Map<String, Object> body = debited
                    ? TestOrg.entryBody("Into a closing account", account, bank, 5_000)
                    : TestOrg.entryBody("Out of a closing account", bank, account, 5_000);
            List<Api.Reply> raced = Concurrency.round(
                    "a custom account closed while entries post to it",
                    entries + 1,
                    entries + 1,
                    number -> Concurrency.noServerError(
                            number == 0
                                    ? api.post("/api/v1/accounts/" + account + "/close", null)
                                    : api.post("/api/v1/entries", body, Keys.fresh()),
                            number == 0 ? "the closing" : "an entry"));
            Api.Reply closing = raced.getFirst();
            List<Api.Reply> posted = raced.subList(1, raced.size());
            Api.Reply now = api.get("/api/v1/accounts/" + account).expect(200);
            if (closing.status() == 200) {
                assertThat(posted).as("entries that met the account closed").allSatisfy(entry -> {
                    assertThat(entry.status()).as(entry.text()).isEqualTo(422);
                    assertThat(entry.problem()).isEqualTo("account-closed");
                });
                assertThat(now.string("/status")).isEqualTo("closed");
                assertThat(now.number("/balance/balance")).isZero();
            } else {
                assertThat(closing.status())
                        .as("the closing after an entry → " + closing.text())
                        .isEqualTo(409);
                assertThat(closing.problem()).isEqualTo("account-has-balance");
                assertThat(posted)
                        .as("entries into an account that stayed open")
                        .allSatisfy(entry ->
                                assertThat(entry.status()).as(entry.text()).isEqualTo(201));
                assertThat(now.string("/status")).isEqualTo("active");
                assertThat(now.number("/balance/balance")).isEqualTo((debited ? 5_000L : -5_000L) * entries);
            }
            Invariants.hold(organization.id);
        }
    }

    /**
     * The folder of balances against the closing of a custom account whose balance is all in pending deltas: the
     * folder deletes a batch of deltas and adds it to the balance row, the closing locks that row and reads the totals
     * and the deltas left in one statement. Whether the folder runs before, after or meanwhile, the closing reads the
     * balance the lines add up to: it closes the account in the rounds where they add up to zero and is refused with
     * that balance in the others. Afterwards nothing of the account is pending and its row holds every line once.
     */
    @Test
    void theFolderAgainstTheClosingOfAnAccountWithPendingDeltasReadsEachDeltaOnce() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID expenses = expensesGroup(api);
        UUID bank = organization.account("payout_bank");
        int pairs = TestRun.scaled(60, 200);
        for (int round = 1; round <= Concurrency.rounds() * 2; round++) {
            // What other tests left to fold goes first, so that the race's folders reach this account's deltas.
            Jobs.foldBalances();
            UUID account = customAccount(api, expenses);
            boolean addsUpToZero = round % 2 == 0;
            Map<String, Object> toFold = TestOrg.entryBody("A delta to fold", account, bank, 700);
            Map<String, Object> back = TestOrg.entryBody("A delta that takes it back", bank, account, 700);
            Concurrency.round(
                    "deltas left on a custom account",
                    8,
                    pairs * 2,
                    number -> Concurrency.noServerError(
                                    api.post(
                                            "/api/v1/entries",
                                            addsUpToZero && number % 2 == 1 ? back : toFold,
                                            Keys.fresh()),
                                    "an entry")
                            .expect(201));
            long debits = addsUpToZero ? 700L * pairs : 700L * pairs * 2;
            long credits = addsUpToZero ? 700L * pairs : 0L;
            assertThat(pendingDeltas(account))
                    .as("the account's lines wait as deltas")
                    .isEqualTo(pairs * 2L);
            List<Api.Reply> raced = Concurrency.round("the folder against the closing of an account", 4, 4, number -> {
                if (number == 0) {
                    return Concurrency.noServerError(
                            api.post("/api/v1/accounts/" + account + "/close", null), "the closing");
                }
                Jobs.foldBalances();
                return null;
            });
            Api.Reply closing = raced.getFirst();
            if (addsUpToZero) {
                assertThat(closing.status())
                        .as("lines that add up to zero → " + closing.text())
                        .isEqualTo(200);
            } else {
                assertThat(closing.status())
                        .as("lines with a balance → " + closing.text())
                        .isEqualTo(409);
                assertThat(closing.problem()).isEqualTo("account-has-balance");
                assertThat(closing.number("/balance"))
                        .as("the balance the closing read")
                        .isEqualTo(debits - credits);
            }
            Jobs.foldBalances();
            assertThat(pendingDeltas(account)).as("deltas left after folding").isZero();
            assertThat(foldedTotals(account))
                    .as("debits and credits folded once")
                    .containsExactly(debits, credits);
            Api.Reply now = api.get("/api/v1/accounts/" + account).expect(200);
            assertThat(now.string("/status")).isEqualTo(addsUpToZero ? "closed" : "active");
            assertThat(now.number("/balance/balance")).isEqualTo(debits - credits);
            Invariants.hold(organization.id);
        }
    }

    /**
     * Two expiry jobs at once over many holds past their expiry, spread over a few wallets: each job takes the holds
     * the other has not locked, then the balances of their accounts in account order. Each hold expires once, with
     * one event, and what each wallet held comes back whole: nothing stays held and every balance is what it was.
     */
    @Test
    void twoExpiryJobsAtOnceExpireEachHoldOnce() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        List<TestOrg.Wallet> wallets = new ArrayList<>();
        for (int index = 0; index < 4; index++) {
            TestOrg.Wallet wallet = organization.wallet("customer");
            organization.fund(wallet, 10_000_000L);
            wallets.add(wallet);
        }
        int holds = TestRun.scaled(160, 600);
        for (int round = 1; round <= Concurrency.rounds(); round++) {
            // Holds other tests left past their expiry go first, so that both jobs meet on this organization's.
            Jobs.expireHolds();
            Concurrency.round(
                    "holds placed to expire",
                    8,
                    holds,
                    number -> place(api, wallets.get(number % wallets.size()), 1_000L + number, 60));
            TestApplication.CLOCK.advance(Duration.ofSeconds(61));
            Concurrency.round("two expiry jobs at once", 2, 2, number -> {
                Jobs.expireHolds();
                return null;
            });
            assertThat(holdsNotExpiredOnce(organization.id))
                    .as("holds not expired, or expired more than once")
                    .isZero();
            for (TestOrg.Wallet wallet : wallets) {
                Api.Reply now = walletNow(api, wallet);
                assertThat(now.number("/account/balance/held"))
                        .as("what a wallet still holds")
                        .isZero();
                assertThat(now.number("/account/balance/balance"))
                        .as("an expiry moves no money")
                        .isEqualTo(10_000_000L);
            }
            Invariants.hold(organization.id);
        }
    }

    /**
     * A hold placed on a wallet while the wallet is closed and while an entry takes the wallet's money out: the three
     * meet on the wallet's balance, which the closing takes for update and the hold and the entry update in place.
     * However they fall, the money serves one of them. The closing succeeds only after the entry emptied the wallet,
     * and the hold is then refused for want of funds or because the wallet is closed; while the wallet keeps its money
     * the closing is refused, and either the hold sets the money apart and the entry is refused, or the entry takes it
     * and the hold is refused.
     */
    @Test
    void aHoldPlacedWhileItsWalletClosesEndsOneWayOnly() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID bank = organization.account("payout_bank");
        for (int round = 1; round <= Concurrency.rounds() * 2; round++) {
            TestOrg.Wallet wallet = organization.wallet("customer");
            organization.fund(wallet, 8_000);
            Map<String, Object> emptying = TestOrg.entryBody("The wallet emptied", wallet.accountId(), bank, 8_000);
            List<Api.Reply> raced = Concurrency.round(
                    "a hold placed while its wallet closes",
                    3,
                    3,
                    number -> Concurrency.noServerError(
                            switch (number) {
                                case 0 -> api.post("/api/v1/wallets/" + wallet.id() + "/close", null);
                                case 1 -> api.post("/api/v1/holds", holdBody(wallet, 8_000, 3_600), Keys.fresh());
                                default -> api.post("/api/v1/entries", emptying, Keys.fresh());
                            },
                            "operation " + number + " of the race"));
            Api.Reply closing = raced.get(0);
            Api.Reply hold = raced.get(1);
            Api.Reply entry = raced.get(2);
            Api.Reply now = walletNow(api, wallet);
            assertThat(hold.status() == 201 && entry.status() == 201)
                    .as("the wallet's money served both")
                    .isFalse();
            if (closing.status() == 200) {
                assertThat(entry.status())
                        .as("the entry before the closing → " + entry.text())
                        .isEqualTo(201);
                assertThat(hold.status()).as("the hold → " + hold.text()).isEqualTo(422);
                assertThat(hold.problem()).isIn("insufficient-available-funds", "account-takes-no-holds");
                assertThat(now.string("/status")).isEqualTo("closed");
                assertThat(now.number("/account/balance/balance")).isZero();
            } else {
                assertThat(closing.status())
                        .as("the closing of a wallet with money → " + closing.text())
                        .isEqualTo(409);
                assertThat(closing.problem()).isEqualTo("account-has-balance");
                assertThat(now.string("/status")).isEqualTo("active");
                if (hold.status() == 201) {
                    assertThat(entry.status())
                            .as("the entry against held money → " + entry.text())
                            .isEqualTo(422);
                    assertThat(entry.problem()).isEqualTo("insufficient-funds");
                    assertThat(now.number("/account/balance/balance")).isEqualTo(8_000);
                    assertThat(now.number("/account/balance/held")).isEqualTo(8_000);
                } else {
                    assertThat(hold.status())
                            .as("the hold after the entry → " + hold.text())
                            .isEqualTo(422);
                    assertThat(hold.problem()).isEqualTo("insufficient-available-funds");
                    assertThat(entry.status()).as("the entry → " + entry.text()).isEqualTo(201);
                    assertThat(now.number("/account/balance/balance")).isZero();
                }
            }
            if (hold.status() != 201) {
                assertThat(now.number("/account/balance/held"))
                        .as("what a refused hold left held")
                        .isZero();
                assertThat(activeHolds(wallet.accountId()))
                        .as("holds a refused hold left")
                        .isZero();
            }
            Invariants.hold(organization.id);
        }
    }

    /**
     * A capture into a wallet while that wallet is closed: the capture takes the held wallet's balance and the
     * destination's in account order, the closing takes the destination's account row and then its balance.
     * Whichever comes first, it ends one way: the destination closed with nothing in it, the capture refused as
     * account-closed and the hold still active with its money; or the money captured into the destination and the
     * closing refused as account-has-balance.
     */
    @Test
    void aCaptureIntoAWalletBeingClosedEndsOneWayOnly() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet payer = organization.wallet("customer");
        organization.fund(payer, 100_000_000L);
        for (int round = 1; round <= Concurrency.rounds() * 2; round++) {
            TestOrg.Wallet destination = organization.wallet("merchant");
            long before = walletBalance(api, payer);
            UUID hold = place(api, payer, 6_000, 3_600);
            Map<String, Object> capture = Map.of(
                    "amount",
                    6_000,
                    "destinations",
                    List.of(Map.of("accountId", destination.accountId(), "amount", 6_000)));
            List<Api.Reply> raced = Concurrency.round(
                    "a capture into a wallet being closed",
                    2,
                    2,
                    number -> Concurrency.noServerError(
                            number == 0
                                    ? api.post("/api/v1/wallets/" + destination.id() + "/close", null)
                                    : api.post("/api/v1/holds/" + hold + "/capture", capture, Keys.fresh()),
                            number == 0 ? "the closing" : "the capture"));
            Api.Reply closing = raced.get(0);
            Api.Reply captured = raced.get(1);
            Api.Reply now = walletNow(api, destination);
            if (closing.status() == 200) {
                assertThat(captured.status())
                        .as("the capture into a closed wallet → " + captured.text())
                        .isEqualTo(422);
                assertThat(captured.problem()).isEqualTo("account-closed");
                assertThat(holdStatus(api, hold))
                        .as("the hold the refused capture left")
                        .isEqualTo("active");
                assertThat(entries("hold_capture", hold)).isZero();
                assertThat(now.string("/status")).isEqualTo("closed");
                assertThat(now.number("/account/balance/balance")).isZero();
                assertThat(walletBalance(api, payer)).as("the payer, untouched").isEqualTo(before);
                api.post("/api/v1/holds/" + hold + "/release", null).expect(200);
            } else {
                assertThat(closing.status())
                        .as("the closing after the capture → " + closing.text())
                        .isEqualTo(409);
                assertThat(closing.problem()).isEqualTo("account-has-balance");
                assertThat(captured.status())
                        .as("the capture → " + captured.text())
                        .isEqualTo(200);
                assertThat(holdStatus(api, hold)).isEqualTo("captured");
                assertThat(entries("hold_capture", hold)).isEqualTo(1);
                assertThat(now.number("/account/balance/balance")).isEqualTo(6_000);
                assertThat(walletBalance(api, payer))
                        .as("the payer, after the capture")
                        .isEqualTo(before - 6_000);
            }
            assertThat(walletHeld(api, payer)).as("what the payer still holds").isZero();
            Invariants.hold(organization.id);
        }
    }

    /**
     * Releases of a hold against the expiry job at the very instant of the hold's expiry: a release takes the hold's
     * row for update, the job takes due holds skipping the locked ones. One of them ends it, once, with one event,
     * and every release says how it ended: 200 when it ended released, 409 hold-not-active when the job expired it.
     * What it held comes back once and no money moves.
     */
    @Test
    void aReleaseAgainstTheExpiryJobAtItsInstantEndsTheHoldOnceAndSaysHow() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        organization.fund(wallet, 10_000_000L);
        int threads = Concurrency.threads(8, 16);
        for (int round = 1; round <= Concurrency.rounds(); round++) {
            Jobs.expireHolds();
            UUID hold = place(api, wallet, 7_000, 60);
            Instant expiry =
                    Instant.parse(api.get("/api/v1/holds/" + hold).expect(200).string("/expiresAt"));
            List<Api.Reply> raced;
            TestApplication.CLOCK.freezeAt(expiry);
            try {
                raced = Concurrency.round(
                        "a release against the expiry job at its instant", threads, threads, number -> {
                            if (number % 2 == 1) {
                                Jobs.expireHolds();
                                return null;
                            }
                            return Concurrency.noServerError(
                                    api.post("/api/v1/holds/" + hold + "/release", null), "a release");
                        });
            } finally {
                TestApplication.CLOCK.resume();
            }
            String ended = holdStatus(api, hold);
            assertThat(ended).as("how the hold ended").isIn("released", "expired");
            for (int number = 0; number < raced.size(); number += 2) {
                Api.Reply release = raced.get(number);
                if (ended.equals("released")) {
                    assertThat(release.status())
                            .as("a release of a hold that ended released → " + release.text())
                            .isEqualTo(200);
                } else {
                    assertThat(release.status())
                            .as("a release of a hold the job expired → " + release.text())
                            .isEqualTo(409);
                    assertThat(release.problem()).isEqualTo("hold-not-active");
                }
            }
            assertThat(resolutionEvents(organization.id, hold))
                    .as("events that ended the hold")
                    .isEqualTo(1);
            assertThat(walletBalance(api, wallet))
                    .as("an ended hold moves no money")
                    .isEqualTo(10_000_000L);
            assertThat(walletHeld(api, wallet))
                    .as("what it held came back once")
                    .isZero();
            Invariants.hold(organization.id);
        }
    }

    /**
     * A key registration whose answer the rail lost (the rail did register it), and whose clean-up got no answer
     * either, retried by the client with its same Idempotency-Key while the janitor settles the half-done key. The
     * retries come after the minute in which a retry finds its own pending key, as they must for the janitor to act.
     * Whatever the order, the half-done key ends refused, every retry answers 201 with the one key that is active or
     * 409 key-registration-in-progress, and the key is in the ledger and in the rail's directory, or in neither.
     */
    @Test
    void aKeyRegistrationRetriedWhileTheJanitorSettlesItEndsInBothPlacesOrInNeither() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        Scenario.mobileKey(api, wallet);
        TestRail rail = TestApplication.bean(TestRail.class);
        String participant = rail.participantOf(organization.id);
        String path = "/api/v1/wallets/" + wallet.id() + "/payment-keys";
        for (int round = 1; round <= Concurrency.rounds(); round++) {
            String value = mobileValue();
            Map<String, Object> body = Map.of("type", "mobile", "value", value);
            String requestKey = Keys.fresh();
            rail.nextKeys(participant, TestRail.Script.LOST_ANSWER, TestRail.Script.NO_ANSWER);
            Api.Reply first = api.post(path, body, requestKey);
            assertThat(first.status())
                    .as("a registration the rail left unanswered → " + first.text())
                    .isEqualTo(503);
            assertThat(first.problem()).isEqualTo("rail-unavailable");
            UUID halfDone = pendingKey(organization.id, value);
            assertThat(rail.resolve(KeyType.MOBILE, value))
                    .as("the rail registered it, and its answer was lost")
                    .isPresent();
            TestApplication.CLOCK.advance(KEY_WAIT);
            List<Api.Reply> raced =
                    Concurrency.round("a key registration retried while the janitor settles it", 4, 4, number -> {
                        if (number == 0) {
                            Jobs.settleUnfinishedKeys();
                            return null;
                        }
                        return Concurrency.noServerError(api.post(path, body, requestKey), "a retry");
                    });
            Await.until("the janitor settles the half-done key", Duration.ofSeconds(60), () -> {
                Jobs.settleUnfinishedKeys();
                return !"pending".equals(keyStatus(halfDone));
            });
            assertThat(keyStatus(halfDone)).as("the half-done key").isEqualTo("refused");
            List<Api.Reply> retries = raced.subList(1, raced.size());
            for (Api.Reply retry : retries) {
                assertThat(retry.status()).as("a retry → " + retry.text()).isIn(201, 409);
                if (retry.status() == 409) {
                    assertThat(retry.problem()).isEqualTo("key-registration-in-progress");
                }
            }
            Set<UUID> answered = retries.stream()
                    .filter(reply -> reply.status() == 201)
                    .map(Api.Reply::id)
                    .collect(Collectors.toSet());
            List<UUID> active = activeKeys(organization.id, value);
            assertThat(active).as("active keys of the value").hasSizeLessThanOrEqualTo(1);
            assertThat(answered).as("the key the retries answered active").isEqualTo(Set.copyOf(active));
            Optional<TestRail.DirectoryEntry> listed = rail.resolve(KeyType.MOBILE, value);
            if (active.isEmpty()) {
                assertThat(listed).as("a key in neither place").isEmpty();
            } else {
                assertThat(listed.map(TestRail.DirectoryEntry::participantId))
                        .as("a key in both places")
                        .contains(participant);
            }
            Invariants.hold(organization.id);
        }
    }

    /**
     * Two organizations registering the same mobile key at once, each in its own ledger: neither ledger knows the
     * other's key, so the rail's directory decides. One key ends active in its organization and in the directory,
     * under its participant; the other is refused as taken and answered 409 key-already-registered.
     */
    @Test
    void twoOrganizationsRegisteringOneKeyAtOnceLeaveItWithOneOfThem() {
        TestOrg first = TestOrg.create();
        TestOrg second = TestOrg.create();
        List<TestOrg> organizations = List.of(first, second);
        List<TestOrg.Wallet> wallets = List.of(first.wallet("customer"), second.wallet("customer"));
        TestRail rail = TestApplication.bean(TestRail.class);
        for (int round = 1; round <= Concurrency.rounds(); round++) {
            String value = mobileValue();
            List<Api.Reply> raced = Concurrency.round(
                    "two organizations registering one key at once",
                    2,
                    2,
                    number -> Concurrency.noServerError(
                            organizations
                                    .get(number)
                                    .api()
                                    .post(
                                            "/api/v1/wallets/"
                                                    + wallets.get(number).id() + "/payment-keys",
                                            Map.of("type", "mobile", "value", value),
                                            Keys.fresh()),
                            "a registration"));
            assertThat(raced.stream().filter(reply -> reply.status() == 201).count())
                    .as("registrations that won")
                    .isEqualTo(1);
            int winner = raced.get(0).status() == 201 ? 0 : 1;
            Api.Reply lost = raced.get(1 - winner);
            assertThat(lost.status())
                    .as("the other registration → " + lost.text())
                    .isEqualTo(409);
            assertThat(lost.problem()).isEqualTo("key-already-registered");
            assertThat(raced.get(winner).string("/status")).isEqualTo("active");
            assertThat(keyStatuses(organizations.get(winner).id, value))
                    .as("the winner's key")
                    .containsExactly("active");
            assertThat(keyStatuses(organizations.get(1 - winner).id, value))
                    .as("the other's key")
                    .containsExactly("refused");
            assertThat(rail.resolve(KeyType.MOBILE, value).map(TestRail.DirectoryEntry::participantId))
                    .as("the directory's owner of the key")
                    .contains(rail.participantOf(organizations.get(winner).id));
            Invariants.hold(first.id, second.id);
        }
    }

    /**
     * A wallet closed while the worker applies the rail's word that its payment settled (the confirmation was lost,
     * so the worker asked): the worker reads the wallet, then the ledger locks its balance and reads its status again;
     * the closing locks the account and then that balance. The payment ends as ADR 35 and 37 say: completed into a
     * wallet that stays open (the closing refused as account-has-balance), or unapplied into 2600 once the wallet is
     * closed, by the worker's next run when its first entry was refused; never with money in a closed wallet.
     */
    @Test
    void aWalletClosedWhileTheWorkerAppliesItsPaymentNeverKeepsMoneyInIt() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID toReturn = organization.account("incoming_payments_to_return");
        for (int round = 1; round <= Concurrency.rounds() * 2; round++) {
            TestOrg.Wallet wallet = organization.wallet("customer");
            String key = Scenario.mobileKey(api, wallet);
            long amount = 20_000L + round;
            TestRailDesk.Transfer transfer = TestRailDesk.order(KeyType.MOBILE, key, amount);
            assertThat(TestRailDesk.decision(TestRailDesk.deliver(transfer).expect(200)))
                    .isEqualTo("ACCP");
            TestRailDesk.settleSilently(transfer);
            TestApplication.CLOCK.advance(CONFIRMATION_WAIT);
            UUID payment = paymentOf(organization.id, transfer);
            List<Api.Reply> raced =
                    Concurrency.round("a wallet closed while the worker applies its payment", 2, 2, number -> {
                        if (number == 0) {
                            Jobs.resolveAwaitingPayments();
                            return null;
                        }
                        return Concurrency.noServerError(
                                api.post("/api/v1/wallets/" + wallet.id() + "/close", null), "the closing");
                    });
            // An answer the ledger refused because the wallet closed in between is applied again by the next run.
            Jobs.resolveAwaitingPayments();
            Api.Reply closing = raced.get(1);
            Api.Reply now = walletNow(api, wallet);
            assertThat(entries("incoming_payment", payment))
                    .as("entries of the payment")
                    .isEqualTo(1);
            if (closing.status() == 200) {
                assertThat(paymentStatus(payment))
                        .as("a payment for a closed wallet")
                        .isEqualTo("unapplied");
                assertThat(credited("incoming_payment", payment))
                        .as("where its money waits")
                        .isEqualTo(toReturn);
                assertThat(now.string("/status")).isEqualTo("closed");
                assertThat(now.number("/account/balance/balance")).isZero();
            } else {
                assertThat(closing.status())
                        .as("the closing after the credit → " + closing.text())
                        .isEqualTo(409);
                assertThat(closing.problem()).isEqualTo("account-has-balance");
                assertThat(paymentStatus(payment)).isEqualTo("completed");
                assertThat(credited("incoming_payment", payment)).isEqualTo(wallet.accountId());
                assertThat(now.number("/account/balance/balance")).isEqualTo(amount);
            }
            Invariants.hold(organization.id);
        }
    }

    /**
     * A return resolved by its own request and by the worker at once: the request writes it pending, asks the rail
     * and applies the answer; the worker, which takes a pending return as its own once the rail's answer is late,
     * asks the rail about it (or sends the very same message again) and applies the answer too. Both lock the payment
     * and then the return, so it is resolved once: the request answers 200, the payment is returned, and the return's
     * hold is captured by one entry.
     */
    @Test
    void aReturnResolvedByItsRequestAndByTheWorkerAtOnceIsResolvedOnce() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        String key = Scenario.mobileKey(api, wallet);
        for (int round = 1; round <= Concurrency.rounds() * 2; round++) {
            UUID payment = Scenario.pay(api, key, 30_000L + round);
            AtomicBoolean answered = new AtomicBoolean();
            List<Api.Reply> raced =
                    Concurrency.round("a return resolved by its request and by the worker", 2, 2, number -> {
                        if (number == 0) {
                            try {
                                return Concurrency.noServerError(
                                        api.post(
                                                "/api/v1/payments/" + payment + "/return",
                                                Map.of("reason", "requested_by_holder"),
                                                Keys.fresh()),
                                        "the return");
                            } finally {
                                answered.set(true);
                            }
                        }
                        Await.until(
                                "the return written pending, or answered",
                                Duration.ofSeconds(60),
                                () -> answered.get() || returns(payment, "pending") > 0);
                        if (!answered.get()) {
                            // Past the worker's wait for the rail's answer, the pending return is the worker's too.
                            TestApplication.CLOCK.advance(RETURN_WAIT);
                            Jobs.resolvePendingReturns();
                        }
                        return null;
                    });
            assertThat(raced.getFirst().status())
                    .as("the return → " + raced.getFirst().text())
                    .isEqualTo(200);
            assertThat(paymentStatus(payment)).isEqualTo("returned");
            assertThat(returns(payment, "completed")).as("returns completed").isEqualTo(1);
            assertThat(returns(payment, "pending")).as("returns left pending").isZero();
            assertThat(returnCaptures(payment))
                    .as("entries that took the money back to the rail")
                    .isEqualTo(1);
            assertThat(walletBalance(api, wallet)).isZero();
            assertThat(walletHeld(api, wallet)).isZero();
            Invariants.hold(organization.id);
        }
    }

    /**
     * Several returns of one payment at once, the payment's net still kept apart by its merchant's release schedule:
     * each locks the payment's row first; the one that gets it lets the schedule's hold go, sets the net apart in a
     * hold of its own and sends the return, and the others find it in progress or done. One return completes and is
     * answered 200, the others are refused with 409, the schedule's hold is released once and the return's hold is
     * captured by one entry.
     */
    @Test
    void returnsAtOnceOfAPaymentItsReleaseScheduleKeepsApartReturnItOnce() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet merchant = organization.wallet("merchant");
        api.post("/api/v1/wallets/" + merchant.id() + "/pricing/release", Map.of("delaySeconds", 3_600), Keys.fresh())
                .expect(201);
        String key = Scenario.mobileKey(api, merchant);
        int returning = Concurrency.threads(4, 8);
        for (int round = 1; round <= Concurrency.rounds(); round++) {
            UUID payment = Scenario.pay(api, key, 40_000L + round);
            UUID schedule = releaseHold(payment);
            assertThat(holdStatus(api, schedule))
                    .as("the release schedule keeps the net apart")
                    .isEqualTo("active");
            List<Api.Reply> raced = Concurrency.round(
                    "returns at once of a payment its schedule keeps apart",
                    returning,
                    returning,
                    number -> Concurrency.noServerError(
                            api.post(
                                    "/api/v1/payments/" + payment + "/return",
                                    Map.of("reason", "requested_by_holder"),
                                    Keys.fresh()),
                            "a return"));
            assertThat(raced.stream().filter(reply -> reply.status() == 200).count())
                    .as("returns that won")
                    .isEqualTo(1);
            for (Api.Reply reply : raced) {
                if (reply.status() != 200) {
                    assertThat(reply.status())
                            .as("a return that lost → " + reply.text())
                            .isEqualTo(409);
                    assertThat(reply.problem()).isIn("payment-return-in-progress", "payment-already-returned");
                }
            }
            assertThat(paymentStatus(payment)).isEqualTo("returned");
            assertThat(holdStatus(api, schedule))
                    .as("the schedule's hold, let go")
                    .isEqualTo("released");
            assertThat(resolutionEvents(organization.id, schedule))
                    .as("events that ended it")
                    .isEqualTo(1);
            assertThat(returns(payment, "completed")).as("returns completed").isEqualTo(1);
            assertThat(returnCaptures(payment))
                    .as("entries that took the money back to the rail")
                    .isEqualTo(1);
            assertThat(walletBalance(api, merchant)).isZero();
            assertThat(walletHeld(api, merchant)).isZero();
            Invariants.hold(organization.id);
        }
    }

    /**
     * A return asked at the very instant its payment's release schedule ends, while the expiry job runs: the return
     * lets the schedule's hold go before it sets the net apart (and leaves it as it is when it already ended), the
     * job expires the holds whose instant has come. One of them ends the schedule's hold, once; the return is
     * answered 200 whichever it was, the payment is returned, and nothing of the wallet stays held.
     */
    @Test
    void aReturnAskedAtTheInstantItsReleaseScheduleEndsReturnsThePaymentOnce() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet merchant = organization.wallet("merchant");
        api.post("/api/v1/wallets/" + merchant.id() + "/pricing/release", Map.of("delaySeconds", 3_600), Keys.fresh())
                .expect(201);
        String key = Scenario.mobileKey(api, merchant);
        for (int round = 1; round <= Concurrency.rounds() * 2; round++) {
            UUID payment = Scenario.pay(api, key, 45_000L + round);
            UUID schedule = releaseHold(payment);
            Instant expiry = Instant.parse(
                    api.get("/api/v1/holds/" + schedule).expect(200).string("/expiresAt"));
            Jobs.expireHolds();
            List<Api.Reply> raced;
            TestApplication.CLOCK.freezeAt(expiry);
            try {
                raced = Concurrency.round("a return at the instant its release schedule ends", 2, 2, number -> {
                    if (number == 0) {
                        Jobs.expireHolds();
                        return null;
                    }
                    return Concurrency.noServerError(
                            api.post(
                                    "/api/v1/payments/" + payment + "/return",
                                    Map.of("reason", "requested_by_holder"),
                                    Keys.fresh()),
                            "the return");
                });
            } finally {
                TestApplication.CLOCK.resume();
            }
            assertThat(raced.get(1).status())
                    .as("the return → " + raced.get(1).text())
                    .isEqualTo(200);
            assertThat(paymentStatus(payment)).isEqualTo("returned");
            assertThat(holdStatus(api, schedule)).as("the schedule's hold").isIn("released", "expired");
            assertThat(resolutionEvents(organization.id, schedule))
                    .as("events that ended it")
                    .isEqualTo(1);
            assertThat(returns(payment, "completed")).as("returns completed").isEqualTo(1);
            assertThat(returnCaptures(payment))
                    .as("entries that took the money back to the rail")
                    .isEqualTo(1);
            assertThat(walletBalance(api, merchant)).isZero();
            assertThat(walletHeld(api, merchant)).isZero();
            Invariants.hold(organization.id);
        }
    }

    /**
     * Payments whose confirmations were lost, credited by the worker (two runs at once) while the organization's fee
     * changes: each credit takes the organization's price lock shared after its payment's row, the change takes it
     * exclusively. Every payment is completed once, and each is charged the fee version in force at the instant it
     * was credited, never one that came later or one already replaced.
     */
    @Test
    void paymentsTheWorkerCreditsWhileTheFeeChangesPayTheVersionInForceWhenCredited() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet merchant = organization.wallet("merchant");
        String key = Scenario.mobileKey(api, merchant);
        api.post("/api/v1/pricing/fee", fee(1_000), Keys.fresh()).expect(201);
        int payments = TestRun.scaled(12, 40);
        for (int round = 1; round <= Concurrency.rounds(); round++) {
            List<TestRailDesk.Transfer> transfers = new ArrayList<>();
            for (int index = 0; index < payments; index++) {
                TestRailDesk.Transfer transfer = TestRailDesk.order(KeyType.MOBILE, key, 100_000L + index);
                assertThat(TestRailDesk.decision(TestRailDesk.deliver(transfer).expect(200)))
                        .isEqualTo("ACCP");
                TestRailDesk.settleSilently(transfer);
                transfers.add(transfer);
            }
            TestApplication.CLOCK.advance(CONFIRMATION_WAIT);
            int rate = 1_000 + 250 * round;
            Concurrency.round("payments credited by the worker while the fee changes", 3, 3, number -> {
                if (number == 1) {
                    return Concurrency.noServerError(
                                    api.post("/api/v1/pricing/fee", fee(rate), Keys.fresh()), "the change")
                            .expect(201);
                }
                Jobs.resolveAwaitingPayments();
                return null;
            });
            for (TestRailDesk.Transfer transfer : transfers) {
                UUID payment = paymentOf(organization.id, transfer);
                assertThat(paymentStatus(payment))
                        .as("payment of " + transfer.transactionId())
                        .isEqualTo("completed");
                assertThat(entries("incoming_payment", payment))
                        .as("entries of " + payment)
                        .isEqualTo(1);
            }
            assertThat(wrongFeeVersions(organization.id))
                    .as("payments charged a version not in force when credited")
                    .isEmpty();
            Invariants.hold(organization.id);
        }
    }

    /**
     * A fee changed while a return undoes a payment's charges: the change takes the organization's price lock
     * exclusively, the return locks the payment, its return and then the payment's charges, which were written once
     * when the payment was credited. The return gives back exactly what the payment was charged, under the version it
     * was charged with; the new version touches neither the charges nor what comes back, and the merchant ends where
     * it was before the payment.
     */
    @Test
    void aFeeChangedWhileAReturnUndoesThePaymentsChargesGivesBackWhatWasCharged() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet merchant = organization.wallet("merchant");
        String key = Scenario.mobileKey(api, merchant);
        api.post("/api/v1/pricing/fee", fee(1_500), Keys.fresh()).expect(201);
        for (int round = 1; round <= Concurrency.rounds() * 2; round++) {
            long before = walletBalance(api, merchant);
            UUID payment = Scenario.pay(api, key, 200_000L + round);
            long charged = charged(payment);
            UUID tariff = feeTariff(payment);
            assertThat(charged).as("what the payment was charged").isPositive();
            int rate = 1_500 + 100 * round;
            List<Api.Reply> raced = Concurrency.round(
                    "a fee changed while a return undoes the charges",
                    2,
                    2,
                    number -> Concurrency.noServerError(
                            number == 0
                                    ? api.post(
                                            "/api/v1/payments/" + payment + "/return",
                                            Map.of("reason", "requested_by_holder"),
                                            Keys.fresh())
                                    : api.post("/api/v1/pricing/fee", fee(rate), Keys.fresh()),
                            number == 0 ? "the return" : "the change"));
            assertThat(raced.get(0).status())
                    .as("the return → " + raced.get(0).text())
                    .isEqualTo(200);
            assertThat(raced.get(1).status())
                    .as("the change → " + raced.get(1).text())
                    .isEqualTo(201);
            assertThat(paymentStatus(payment)).isEqualTo("returned");
            assertThat(charged(payment))
                    .as("what the payment was charged, never changed")
                    .isEqualTo(charged);
            assertThat(feeTariff(payment)).as("the version it was charged with").isEqualTo(tariff);
            assertThat(chargesUndone(payment)).as("its charges undone").isTrue();
            assertThat(chargesGivenBack(payment))
                    .as("what the return gives back of the charges")
                    .isEqualTo(charged);
            assertThat(walletBalance(api, merchant))
                    .as("the merchant after the return")
                    .isEqualTo(before);
            assertThat(walletHeld(api, merchant)).isZero();
            Invariants.hold(organization.id);
        }
    }

    /**
     * The bank's status report of a batch and its answer to a status query about that batch, applied at once by
     * several exchanges. The bank answers a query by publishing the batch's answers in its outbox, so the answer is a
     * second file that says the same of each payout; both are taken by cursor and each of their transactions is
     * applied in a transaction of its own that locks its payout. Each payout is answered once: paid with one
     * settlement entry, or rejected with one entry that gives its money back to the wallet; the batch ends answered.
     */
    @Test
    void theBanksReportAndItsAnswerToAStatusQueryAppliedAtOnceAnswerEachPayoutOnce() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        Payable payable = payable(organization);
        TestBank bank = TestApplication.bean(TestBank.class);
        String participant = TestApplication.bean(TestRail.class).participantOf(organization.id);
        for (int round = 1; round <= Concurrency.rounds(); round++) {
            organization.fund(payable.wallet(), 1_200_000L);
            List<UUID> payouts = new ArrayList<>();
            for (int index = 0; index < 6; index++) {
                payouts.add(payout(api, payable, 150_000L + index));
            }
            long before = walletBalance(api, payable.wallet());
            api.post("/api/v1/payouts/batches", null).expect(201);
            Jobs.exchangeWithTheBank();
            String batch =
                    uploadOf(bank, participant, payouts.getFirst()).file().messageId();
            Map<String, String> rejected = Map.of(endToEnd(payouts.get(0)), "AC01", endToEnd(payouts.get(1)), "AC04");
            bank.report(batch, rejected);
            // What the bank publishes when it is asked about the batch: the same answers, in a file of their own.
            bank.report(batch, rejected);
            Concurrency.round("the bank's report and its answer to a status query at once", 4, 4, number -> {
                Jobs.exchangeWithTheBank();
                return null;
            });
            Jobs.exchangeWithTheBank();
            long givenBack = 0;
            for (int index = 0; index < payouts.size(); index++) {
                UUID payout = payouts.get(index);
                boolean refused = index < 2;
                assertThat(payoutStatus(payout)).as("payout " + index).isEqualTo(refused ? "rejected" : "paid");
                assertThat(entries("payout_settlement", payout))
                        .as("settlements of payout " + index)
                        .isEqualTo(refused ? 0 : 1);
                assertThat(entries("payout_rejection", payout))
                        .as("rejections of payout " + index)
                        .isEqualTo(refused ? 1 : 0);
                givenBack += refused ? 150_000L + index : 0;
            }
            assertThat(batchStatus(payouts.getFirst())).as("the batch").isEqualTo("answered");
            assertThat(walletBalance(api, payable.wallet()))
                    .as("what the rejections gave back")
                    .isEqualTo(before + givenBack);
            Invariants.hold(organization.id);
        }
    }

    /**
     * A return of paid payouts that arrives while the report that paid them is applied: the bank's notice of the
     * return and its status report, published one after the other (the return first in one round, the report first
     * in the next), taken and applied by several exchanges at once. A return applied before its payout is paid waits
     * and is applied right after the payment, in its transaction; one applied after it gives the money back at once.
     * Either way each payout is paid once and returned once, and its wallet gets back exactly what came back.
     */
    @Test
    void aReturnArrivingWhileItsPayoutsReportIsAppliedPaysAndReturnsEachPayoutOnce() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        Payable payable = payable(organization);
        TestBank bank = TestApplication.bean(TestBank.class);
        String participant = TestApplication.bean(TestRail.class).participantOf(organization.id);
        for (int round = 1; round <= Concurrency.rounds() * 2; round++) {
            organization.fund(payable.wallet(), 1_200_000L);
            List<UUID> payouts = new ArrayList<>();
            for (int index = 0; index < 6; index++) {
                payouts.add(payout(api, payable, 150_000L + index));
            }
            long before = walletBalance(api, payable.wallet());
            api.post("/api/v1/payouts/batches", null).expect(201);
            Jobs.exchangeWithTheBank();
            String batch =
                    uploadOf(bank, participant, payouts.getFirst()).file().messageId();
            List<BankMessages.Returned> returned = new ArrayList<>();
            for (int index = 0; index < 3; index++) {
                BankMessages.Transaction transaction =
                        bank.transactionOf(participant, payouts.get(index)).orElseThrow();
                returned.add(new BankMessages.Returned(
                        transaction.instructionId(), transaction.endToEndId(), transaction.amount(), "AC04"));
            }
            if (round % 2 == 0) {
                bank.returnPaid(participant, returned);
                bank.report(batch, Map.of());
            } else {
                bank.report(batch, Map.of());
                bank.returnPaid(participant, returned);
            }
            Concurrency.round("a return arriving while its payouts' report is applied", 4, 4, number -> {
                Jobs.exchangeWithTheBank();
                return null;
            });
            Jobs.exchangeWithTheBank();
            long cameBack = 0;
            for (int index = 0; index < payouts.size(); index++) {
                UUID payout = payouts.get(index);
                boolean back = index < 3;
                assertThat(payoutStatus(payout)).as("payout " + index).isEqualTo(back ? "returned" : "paid");
                assertThat(entries("payout_settlement", payout))
                        .as("settlements of payout " + index)
                        .isEqualTo(1);
                assertThat(entries("payout_return", payout))
                        .as("returns of payout " + index)
                        .isEqualTo(back ? 1 : 0);
                cameBack += back ? 150_000L + index : 0;
            }
            assertThat(walletBalance(api, payable.wallet()))
                    .as("what came back to the wallet")
                    .isEqualTo(before + cameBack);
            Invariants.hold(organization.id);
        }
    }

    /**
     * A wallet closed while the bank's answer about its payout is applied. The payout's money left the wallet when it
     * was requested, so the wallet is empty and may close while the bank still answers; the answer reads the wallet
     * after the payout's row, and the ledger refuses its entry if the wallet closed in between (the next exchange
     * applies it again). Rejected in one round and returned after paying in the next, the money goes back once, as
     * ADR 60 says: to the wallet while it stays open (the closing refused as account-has-balance), or to 2700 once it
     * is closed.
     */
    @Test
    void aWalletClosedWhileItsPayoutIsAnsweredGetsTheMoneyBackOnce() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestBank bank = TestApplication.bean(TestBank.class);
        UUID payoutsToReturn = organization.account("payouts_to_return");
        for (int round = 1; round <= Concurrency.rounds() * 2; round++) {
            boolean rejection = round % 2 == 1;
            Payable payable = payable(organization);
            String participant = TestApplication.bean(TestRail.class).participantOf(organization.id);
            organization.fund(payable.wallet(), 150_000L);
            UUID payout = payout(api, payable, 150_000L);
            api.post("/api/v1/payouts/batches", null).expect(201);
            Jobs.exchangeWithTheBank();
            BankMessages.Transaction transaction =
                    bank.transactionOf(participant, payout).orElseThrow();
            String batch = uploadOf(bank, participant, payout).file().messageId();
            if (rejection) {
                bank.report(batch, Map.of(transaction.endToEndId(), "AC04"));
            } else {
                bank.report(batch, Map.of());
                Jobs.exchangeWithTheBank();
                assertThat(payoutStatus(payout))
                        .as("the payout before its return")
                        .isEqualTo("paid");
                bank.returnPaid(
                        participant,
                        List.of(new BankMessages.Returned(
                                transaction.instructionId(), transaction.endToEndId(), transaction.amount(), "AC04")));
            }
            List<Api.Reply> raced = Concurrency.round("a wallet closed while its payout is answered", 2, 2, number -> {
                if (number == 0) {
                    Jobs.exchangeWithTheBank();
                    return null;
                }
                return Concurrency.noServerError(
                        api.post("/api/v1/wallets/" + payable.wallet().id() + "/close", null), "the closing");
            });
            // An answer refused because the wallet closed in between is applied again by the next exchange.
            Jobs.exchangeWithTheBank();
            String kind = rejection ? "payout_rejection" : "payout_return";
            Api.Reply closing = raced.get(1);
            Api.Reply now = walletNow(api, payable.wallet());
            assertThat(payoutStatus(payout)).isEqualTo(rejection ? "rejected" : "returned");
            assertThat(entries(kind, payout))
                    .as("entries that gave the payout's money back")
                    .isEqualTo(1);
            if (closing.status() == 200) {
                assertThat(creditedTo(payout)).isEqualTo("payouts_to_return");
                assertThat(credited(kind, payout))
                        .as("where the money went back")
                        .isEqualTo(payoutsToReturn);
                assertThat(now.string("/status")).isEqualTo("closed");
                assertThat(now.number("/account/balance/balance")).isZero();
            } else {
                assertThat(closing.status())
                        .as("the closing after the money came back → " + closing.text())
                        .isEqualTo(409);
                assertThat(closing.problem()).isEqualTo("account-has-balance");
                assertThat(creditedTo(payout)).isEqualTo("wallet");
                assertThat(credited(kind, payout)).isEqualTo(payable.wallet().accountId());
                assertThat(now.number("/account/balance/balance")).isEqualTo(150_000L);
            }
            Invariants.hold(organization.id);
        }
    }

    /**
     * An approval of an adjustment racing the arrival of the late line that closes the same difference on its own:
     * both lock the organization's reconciliation first. It ends one way: the approval first, its adjusting entry
     * recorded, and the late line then opens a late difference that undoes it; or the line first, the difference
     * closed as late with no entry, its proposal cancelled, and the approval refused with 409.
     */
    @Test
    void anApprovalRacingTheLateLineThatClosesItsDifferenceEndsOneWayOnly() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        Api operator = organization.member(Role.OPERATOR);
        TestOrg.Wallet wallet = organization.wallet("customer");
        String key = Scenario.mobileKey(api, wallet);
        String participant = TestApplication.bean(TestRail.class).participantOf(organization.id);
        for (int round = 1; round <= Concurrency.rounds() * 2; round++) {
            Scenario.pay(api, key, 50_000L + round);
            Scenario.pay(api, key, 60_000L + round);
            TestEvents.publish();
            SettlementDay day = SettlementDay.of(participant);
            day.late(day.settled().size() - 1);
            day.publish();
            reconcile(api);
            UUID difference = openDifference(organization.id, "missing_in_rail");
            UUID proposal = operator.post(
                            "/api/v1/reconciliation/differences/" + difference + "/adjustments",
                            Map.of("note", "Adjust the line the file left out"),
                            Keys.fresh())
                    .expect(201)
                    .id();
            SettlementDay.of(participant).publish();
            api.post("/api/v1/reconciliation/mailbox/read", null).expect(200);
            TestEvents.publish();
            TestApplication.CLOCK.advance(Duration.ofSeconds(6));
            List<Api.Reply> raced =
                    Concurrency.round("an approval racing the late line of its difference", 2, 2, number -> {
                        if (number == 0) {
                            Jobs.reconcile();
                            return null;
                        }
                        return Concurrency.noServerError(
                                organization
                                        .owner()
                                        .post(
                                                "/api/v1/reconciliation/adjustments/" + proposal + "/approve",
                                                Map.of("note", "Approved"),
                                                Keys.fresh()),
                                "the approval");
                    });
            TestEvents.publish();
            TestApplication.CLOCK.advance(Duration.ofSeconds(6));
            Jobs.reconcile();
            TestEvents.publish();
            Api.Reply approval = raced.get(1);
            if (approval.status() == 200) {
                assertThat(closedHow(difference)).isEqualTo("adjusted");
                assertThat(adjustments(difference))
                        .as("adjusting entries of the difference")
                        .isEqualTo(1);
                assertThat(undoing(difference))
                        .as("late differences that undo the adjustment")
                        .isEqualTo(1);
            } else {
                assertThat(approval.status())
                        .as("the approval after the late line → " + approval.text())
                        .isEqualTo(409);
                assertThat(approval.problem()).isIn("adjustment-not-pending", "difference-not-open");
                assertThat(closedHow(difference)).isEqualTo("late");
                assertThat(adjustments(difference))
                        .as("no entry for a line that was only late")
                        .isZero();
                assertThat(undoing(difference))
                        .as("late differences that undo nothing")
                        .isZero();
            }
            assertThat(pendingProposals(difference))
                    .as("proposals left pending on the closed difference")
                    .isZero();
            Invariants.hold(organization.id);
        }
    }

    /**
     * A member removed while requests with their token are under way: the removal locks the organization and
     * revokes the member's tokens, each request authenticates the token on its own. No request that starts after the
     * removal was answered gets through: each is 401, and so is the token afterwards.
     */
    @Test
    void aMemberRemovedWhileTheirTokenWorksLetsNoLaterRequestThrough() {
        TestOrg organization = TestOrg.create();
        int operations = TestRun.scaled(400, 1_600);
        for (int round = 1; round <= Concurrency.rounds(); round++) {
            TestOrg.Person member = organization.memberPerson(Role.ADMIN);
            Api.Reply created = member.session()
                    .in(organization.id)
                    .post(
                            "/api/v1/organization/tokens",
                            Map.of("name", "a member's token " + round, "scopes", List.of("entries.view")))
                    .expect(201);
            Api token = Api.token(created.string("/secret"), organization.id);
            token.get("/api/v1/entries?limit=1").expect(200);
            AtomicBoolean removed = new AtomicBoolean();
            List<String> passedAfter = Collections.synchronizedList(new ArrayList<>());
            Concurrency.round("a member removed while their token works", 16, operations, number -> {
                if (number == operations / 2) {
                    Concurrency.noServerError(
                                    organization.owner().delete("/api/v1/organization/members/" + member.userId()),
                                    "the removal")
                            .expect(204);
                    removed.set(true);
                    return null;
                }
                boolean afterRemoval = removed.get();
                Api.Reply reply = Concurrency.noServerError(token.get("/api/v1/entries?limit=1"), "a use of the token");
                if (afterRemoval && reply.status() != 401) {
                    passedAfter.add(number + " → " + reply.status());
                }
                return null;
            });
            assertThat(passedAfter)
                    .as("requests that started after the removal was answered and got through")
                    .isEmpty();
            assertThat(token.get("/api/v1/entries?limit=1").status())
                    .as("the removed member's token")
                    .isEqualTo(401);
            Invariants.hold(organization.id);
        }
    }

    /**
     * Evaluations of the invariants asked through the API by the owner while the worker's invariant job evaluates the
     * organizations with new activity, this one among them: one evaluation of an organization runs at a time, and
     * whoever finds one running is told so (202 to a request) instead of starting another. Every request is answered
     * 200 or 202, an evaluation that ran finds no rule failing, and none is left running afterwards.
     */
    @Test
    void evaluationsAskedThroughTheApiWhileTheWorkersJobEvaluatesRunOneAtATime() {
        TestOrg organization = TestOrg.create();
        Api owner = organization.owner();
        TestOrg.Wallet wallet = organization.wallet("customer");
        InvariantJob job = TestApplication.bean(InvariantJob.class);
        TestEvents.publish();
        // A first run covers what other tests left, so that the runs of the rounds evaluate little but this one.
        job.evaluate();
        for (int round = 1; round <= Concurrency.rounds(); round++) {
            organization.fund(wallet, 10_000L + round);
            TestEvents.publish();
            AtomicBoolean evaluated = new AtomicBoolean();
            List<List<Api.Reply>> raced =
                    Concurrency.round("evaluations through the API while the worker's job runs", 3, 3, number -> {
                        if (number == 0) {
                            try {
                                job.evaluate();
                            } finally {
                                evaluated.set(true);
                            }
                            return List.of();
                        }
                        List<Api.Reply> replies = new ArrayList<>();
                        do {
                            replies.add(Concurrency.noServerError(
                                    owner.post("/api/v1/invariants/evaluations", null), "an evaluation"));
                        } while (!evaluated.get() && replies.size() < 20);
                        return replies;
                    });
            List<Api.Reply> replies = raced.stream().flatMap(List::stream).toList();
            assertThat(replies).as("evaluations asked").isNotEmpty();
            for (Api.Reply reply : replies) {
                assertThat(reply.status())
                        .as("an evaluation asked → " + reply.text())
                        .isIn(200, 202);
                if (reply.status() == 200) {
                    assertThat(reply.number("/failing"))
                            .as("rules failing in an evaluation that ran → " + reply.text())
                            .isZero();
                }
            }
            Api.Reply settled =
                    Await.value("no evaluation of the organization left running", Duration.ofSeconds(60), () -> {
                        Api.Reply read = owner.get("/api/v1/invariants").expect(200);
                        JsonNode running = read.at("/evaluation/runningSince");
                        return running.isNull() || running.isMissingNode() ? read : null;
                    });
            assertThat(settled.number("/failing"))
                    .as("rules failing in the last evaluation → " + settled.text())
                    .isZero();
            Invariants.hold(organization.id);
        }
    }

    private static UUID expensesGroup(Api api) {
        for (JsonNode account : api.get("/api/v1/accounts").expect(200).at("/items")) {
            if ("5000".equals(account.get("code").asString())) {
                return UUID.fromString(account.get("id").asString());
            }
        }
        throw new AssertionError("The chart has no expenses group 5000");
    }

    /** A new posting account in COP under the group, with no balance constraint: it may go negative. */
    private static UUID customAccount(Api api, UUID group) {
        String segment =
                UUID.randomUUID().toString().replace("-", "").substring(0, 10).toUpperCase(Locale.ROOT);
        return api.post(
                        "/api/v1/accounts",
                        Map.of(
                                "parentId",
                                group,
                                "code",
                                "5000.C" + segment,
                                "name",
                                "Shared costs (synthetic)",
                                "kind",
                                "posting",
                                "currency",
                                "COP"),
                        Keys.fresh())
                .expect(201)
                .id();
    }

    private static Map<String, Object> holdBody(TestOrg.Wallet wallet, long amount, int seconds) {
        return Map.of(
                "accountId",
                wallet.accountId(),
                "amount",
                amount,
                "currency",
                "COP",
                "description",
                "A hold of the races",
                "expiresIn",
                seconds);
    }

    private static UUID place(Api api, TestOrg.Wallet wallet, long amount, int seconds) {
        return api.post("/api/v1/holds", holdBody(wallet, amount, seconds), Keys.fresh())
                .expect(201)
                .id();
    }

    private static String holdStatus(Api api, UUID hold) {
        return api.get("/api/v1/holds/" + hold).expect(200).string("/status");
    }

    private static Api.Reply walletNow(Api api, TestOrg.Wallet wallet) {
        return api.get("/api/v1/wallets/" + wallet.id()).expect(200);
    }

    private static long walletBalance(Api api, TestOrg.Wallet wallet) {
        return walletNow(api, wallet).number("/account/balance/balance");
    }

    private static long walletHeld(Api api, TestOrg.Wallet wallet) {
        return walletNow(api, wallet).number("/account/balance/held");
    }

    /** A number one query with one parameter answers. */
    private static long longOf(String sql, String name, Object value) {
        return TestApplication.jdbc()
                .sql(sql)
                .param(name, value)
                .query(Long.class)
                .single();
    }

    /** The entries of that kind that come from that operation. */
    private static long entries(String kind, UUID origin) {
        return TestApplication.jdbc()
                .sql("SELECT count(*) FROM ledger.entries WHERE kind = :kind AND origin_id = :origin")
                .param("kind", kind)
                .param("origin", origin)
                .query(Long.class)
                .single();
    }

    /** The account that the one credit line of the entry of that kind, from that operation, credits. */
    private static UUID credited(String kind, UUID origin) {
        return TestApplication.jdbc()
                .sql("""
                        SELECT l.account_id FROM ledger.entry_lines l JOIN ledger.entries e ON e.id = l.entry_id
                        WHERE e.kind = :kind AND e.origin_id = :origin AND l.side = 'credit'""")
                .param("kind", kind)
                .param("origin", origin)
                .query(UUID.class)
                .single();
    }

    private static long activeHolds(UUID accountId) {
        return longOf(
                "SELECT count(*) FROM ledger.holds WHERE account_id = :account AND status = 'active'",
                "account",
                accountId);
    }

    private static long pendingDeltas(UUID accountId) {
        return longOf("SELECT count(*) FROM ledger.balance_deltas WHERE account_id = :account", "account", accountId);
    }

    /** The debits and credits folded into the account's balance row. */
    private static long[] foldedTotals(UUID accountId) {
        return TestApplication.jdbc()
                .sql("SELECT debits, credits FROM ledger.balances WHERE account_id = :account")
                .param("account", accountId)
                .query((row, number) -> new long[] {row.getLong("debits"), row.getLong("credits")})
                .single();
    }

    /** The organization's holds that are not expired, or whose hold.expired events are not exactly one. */
    private static long holdsNotExpiredOnce(UUID organizationId) {
        return longOf("""
                SELECT count(*) FROM ledger.holds h
                LEFT JOIN (SELECT o.message::jsonb #>> '{data,holdId}' AS hold_id, count(*) AS events
                           FROM common.outbox o WHERE o.organization_id = :org AND o.event_type = 'hold.expired'
                           GROUP BY 1) e ON e.hold_id = h.id::text
                WHERE h.organization_id = :org AND (h.status <> 'expired' OR coalesce(e.events, 0) <> 1)""", "org", organizationId);
    }

    /** The events that ended the hold: captured, released or expired. */
    private static long resolutionEvents(UUID organizationId, UUID hold) {
        return TestApplication.jdbc()
                .sql("""
                        SELECT count(*) FROM common.outbox WHERE organization_id = :org
                        AND event_type IN ('hold.captured', 'hold.released', 'hold.expired')
                        AND message::jsonb #>> '{data,holdId}' = :hold""")
                .param("org", organizationId)
                .param("hold", hold.toString())
                .query(Long.class)
                .single();
    }

    private static String paymentStatus(UUID payment) {
        return TestApplication.jdbc()
                .sql("SELECT status FROM payments.incoming_payments WHERE id = :id")
                .param("id", payment)
                .query(String.class)
                .single();
    }

    /** The ledger's payment of a transfer the rail delivered. */
    private static UUID paymentOf(UUID organizationId, TestRailDesk.Transfer transfer) {
        return TestApplication.jdbc()
                .sql("""
                        SELECT id FROM payments.incoming_payments
                        WHERE organization_id = :org AND rail_transaction_id = :transaction""")
                .param("org", organizationId)
                .param("transaction", transfer.transactionId())
                .query(UUID.class)
                .single();
    }

    /** The hold with which the payment's release schedule keeps its net apart. */
    private static UUID releaseHold(UUID payment) {
        return TestApplication.jdbc()
                .sql("""
                        SELECT release_hold_id FROM payments.incoming_payments
                        WHERE id = :id AND release_hold_id IS NOT NULL""")
                .param("id", payment)
                .query(UUID.class)
                .single();
    }

    private static long returns(UUID payment, String status) {
        return TestApplication.jdbc()
                .sql("""
                        SELECT count(*) FROM payments.payment_returns
                        WHERE payment_id = :payment AND status = :status""")
                .param("payment", payment)
                .param("status", status)
                .query(Long.class)
                .single();
    }

    /** The captures of the holds with which the payment's returns set its net apart. */
    private static long returnCaptures(UUID payment) {
        return longOf("""
                SELECT count(*) FROM ledger.entries e JOIN payments.payment_returns r ON r.hold_id = e.origin_id
                WHERE r.payment_id = :payment AND e.kind = 'hold_capture'""", "payment", payment);
    }

    /** What the payment was charged: its amount minus the net its wallet kept. */
    private static long charged(UUID payment) {
        return longOf(
                "SELECT amount - net_amount FROM pricing.payment_charges WHERE payment_id = :payment",
                "payment",
                payment);
    }

    /** The fee version the payment was charged with. */
    private static UUID feeTariff(UUID payment) {
        return TestApplication.jdbc()
                .sql("""
                        SELECT fee_tariff_id FROM pricing.payment_charge_lines
                        WHERE payment_id = :payment AND concept = 'fee'""")
                .param("payment", payment)
                .query(UUID.class)
                .single();
    }

    private static boolean chargesUndone(UUID payment) {
        return TestApplication.jdbc()
                .sql("""
                        SELECT undone_at IS NOT NULL FROM pricing.payment_charges WHERE payment_id = :payment""")
                .param("payment", payment)
                .query(Boolean.class)
                .single();
    }

    /** What the return's own entry took out of the charges' accounts: what it gave back of the charges. */
    private static long chargesGivenBack(UUID payment) {
        return longOf("""
                SELECT coalesce(sum(l.amount), 0) FROM ledger.entry_lines l JOIN ledger.entries e ON e.id = l.entry_id
                JOIN payments.payment_returns r ON r.id = e.origin_id
                WHERE r.payment_id = :payment AND e.kind = 'payment_return' AND l.side = 'debit'""", "payment", payment);
    }

    /** The organization's payments charged a default fee that was not the one in force when they were credited. */
    private static List<String> wrongFeeVersions(UUID organizationId) {
        return TestApplication.jdbc()
                .sql("""
                        SELECT c.payment_id::text FROM pricing.payment_charges c
                        JOIN pricing.payment_charge_lines l ON l.payment_id = c.payment_id AND l.concept = 'fee'
                        JOIN pricing.fee_tariffs t ON t.id = l.fee_tariff_id
                        WHERE c.organization_id = :org AND (t.effective_from > c.credited_at OR EXISTS (
                            SELECT 1 FROM pricing.fee_tariffs later WHERE later.organization_id = c.organization_id
                            AND later.wallet_id IS NULL AND later.effective_from > t.effective_from
                            AND later.effective_from <= c.credited_at))""")
                .param("org", organizationId)
                .query(String.class)
                .list();
    }

    private static Map<String, Object> fee(int rate) {
        Map<String, Object> fee = new HashMap<>();
        fee.put("rate", rate);
        fee.put("fixedAmount", 0);
        return fee;
    }

    /** A new wallet with its holder's document and one bank account to pay it out to. */
    private static Payable payable(TestOrg organization) {
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        api.put("/api/v1/wallets/" + wallet.id() + "/holder/document", Map.of("type", "cc", "number", document()))
                .expect(200);
        UUID destination = api.post(
                        "/api/v1/wallets/" + wallet.id() + "/payout-destinations",
                        Map.of("bankCode", "9001", "accountType", "savings", "accountNumber", "1234567890"),
                        Keys.fresh())
                .expect(201)
                .id();
        return new Payable(wallet, destination);
    }

    private static UUID payout(Api api, Payable payable, long amount) {
        return api.post(
                        "/api/v1/payouts",
                        Map.of(
                                "walletId",
                                payable.wallet().id(),
                                "destinationId",
                                payable.destination(),
                                "amount",
                                amount),
                        Keys.fresh())
                .expect(201)
                .id();
    }

    /** The batch file the participant uploaded with the payout in it. */
    private static TestBank.Uploaded uploadOf(TestBank bank, String participant, UUID payout) {
        String endToEnd = endToEnd(payout);
        return bank.uploadsOf(participant).stream()
                .filter(uploaded -> uploaded.batch().transactions().stream()
                        .anyMatch(transaction -> transaction.endToEndId().equals(endToEnd)))
                .findFirst()
                .orElseThrow();
    }

    /** A payout's end-to-end identifier in the bank's files: its identifier without hyphens. */
    private static String endToEnd(UUID payout) {
        return payout.toString().replace("-", "");
    }

    private static String payoutStatus(UUID payout) {
        return TestApplication.jdbc()
                .sql("SELECT status FROM payouts.payouts WHERE id = :id")
                .param("id", payout)
                .query(String.class)
                .single();
    }

    private static String creditedTo(UUID payout) {
        return TestApplication.jdbc()
                .sql("SELECT coalesce(credited_to, 'none') FROM payouts.payouts WHERE id = :id")
                .param("id", payout)
                .query(String.class)
                .single();
    }

    private static String batchStatus(UUID payout) {
        return TestApplication.jdbc()
                .sql("""
                        SELECT b.status FROM payouts.batches b JOIN payouts.payouts p ON p.batch_id = b.id
                        WHERE p.id = :id""")
                .param("id", payout)
                .query(String.class)
                .single();
    }

    /** A citizen's identity number of ten digits, a fresh one each time: a document belongs to one holder. */
    private static String document() {
        long digits = Math.floorMod(UUID.randomUUID().getLeastSignificantBits(), 9_000_000_000L);
        return Long.toString(1_000_000_000L + digits);
    }

    /** A Colombian mobile number nobody registered yet: ten digits starting with 3. */
    private static String mobileValue() {
        return "3"
                + String.format(
                        Locale.ROOT,
                        "%09d",
                        Math.floorMod(UUID.randomUUID().getLeastSignificantBits(), 1_000_000_000L));
    }

    private static UUID pendingKey(UUID organizationId, String value) {
        return TestApplication.jdbc()
                .sql("""
                        SELECT id FROM payments.wallet_keys
                        WHERE organization_id = :org AND key_value = :value AND status = 'pending'""")
                .param("org", organizationId)
                .param("value", value)
                .query(UUID.class)
                .single();
    }

    private static String keyStatus(UUID key) {
        return TestApplication.jdbc()
                .sql("SELECT status FROM payments.wallet_keys WHERE id = :id")
                .param("id", key)
                .query(String.class)
                .single();
    }

    private static List<String> keyStatuses(UUID organizationId, String value) {
        return TestApplication.jdbc()
                .sql("""
                        SELECT status FROM payments.wallet_keys
                        WHERE organization_id = :org AND key_value = :value""")
                .param("org", organizationId)
                .param("value", value)
                .query(String.class)
                .list();
    }

    private static List<UUID> activeKeys(UUID organizationId, String value) {
        return TestApplication.jdbc()
                .sql("""
                        SELECT id FROM payments.wallet_keys
                        WHERE organization_id = :org AND key_value = :value AND status = 'active'""")
                .param("org", organizationId)
                .param("value", value)
                .query(UUID.class)
                .list();
    }

    /** Reads the mailbox and reconciles what it read, once the ledger's copy has caught up. */
    private static void reconcile(Api api) {
        api.post("/api/v1/reconciliation/mailbox/read", null).expect(200);
        TestEvents.publish();
        TestApplication.CLOCK.advance(Duration.ofSeconds(6));
        Jobs.reconcile();
        TestEvents.publish();
    }

    private static UUID openDifference(UUID organizationId, String type) {
        return TestApplication.jdbc()
                .sql("""
                        SELECT id FROM reconciliation.differences
                        WHERE organization_id = :org AND status = 'open' AND type = :type""")
                .param("org", organizationId)
                .param("type", type)
                .query(UUID.class)
                .single();
    }

    /** How the difference closed, or open while it is not. */
    private static String closedHow(UUID difference) {
        return TestApplication.jdbc()
                .sql("SELECT coalesce(closed_how, status) FROM reconciliation.differences WHERE id = :id")
                .param("id", difference)
                .query(String.class)
                .single();
    }

    private static long adjustments(UUID difference) {
        return longOf("""
                SELECT count(*) FROM ledger.entries e JOIN reconciliation.resolutions r ON r.id = e.origin_id
                WHERE e.kind = 'reconciliation_adjustment' AND r.difference_id = :id""", "id", difference);
    }

    /** The late differences that undo the difference's adjustment. */
    private static long undoing(UUID difference) {
        return longOf(
                "SELECT count(*) FROM reconciliation.differences WHERE undoes_id = :id AND type = 'late'",
                "id",
                difference);
    }

    private static long pendingProposals(UUID difference) {
        return longOf("""
                SELECT count(*) FROM reconciliation.resolutions
                WHERE difference_id = :id AND status = 'pending'""", "id", difference);
    }
}
