package com.iamcesarcuellar.ledger.tests.edgecases;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.common.invariants.InvariantEvaluator;
import com.iamcesarcuellar.ledger.identity.Role;
import com.iamcesarcuellar.ledger.payments.KeyType;
import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Await;
import com.iamcesarcuellar.ledger.testing.Concurrency;
import com.iamcesarcuellar.ledger.testing.Footprint;
import com.iamcesarcuellar.ledger.testing.Invariants;
import com.iamcesarcuellar.ledger.testing.Jobs;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.Scenario;
import com.iamcesarcuellar.ledger.testing.SettlementDay;
import com.iamcesarcuellar.ledger.testing.Synthetic;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestBank;
import com.iamcesarcuellar.ledger.testing.TestDatabase;
import com.iamcesarcuellar.ledger.testing.TestEvents;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import com.iamcesarcuellar.ledger.testing.TestRail;
import com.iamcesarcuellar.ledger.testing.TestRailDesk;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Races and rules at the edges of the backend, one test each: the same entry reversed twice at once; two folders of
 * balances at once; one key with two bodies at once; a key used again when its lifetime ends; captures crossed between two
 * wallets; the rail's notice and the worker's question applying one payment's answer at once; a refund and a whole return
 * of one payment at once; two exchanges with the bank at once; two reconcilers of one organization at once; a member
 * removed while their token works; two evaluations of the invariants at once; a session past its limits and a write
 * without its CSRF token; a price changed while payments arrive; and a retry of a key registration that meets the key
 * its twin, a retry of the same request, registered a moment before.
 */
@Tag("edge-cases")
class RacesAtTheEdgesTest {

    @Test
    void theSameEntryReversedTwiceAtOnceIsReversedOnce() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID entry = organization.entry(organization.account("payout_bank"), organization.account("capital"), 5_000);
        List<Api.Reply> reversals = Concurrency.round(
                "one entry reversed twice at once",
                8,
                8,
                number -> Concurrency.noServerError(
                        api.post(
                                "/api/v1/entries/" + entry + "/reverse",
                                Map.of("description", "Reversed at once"),
                                Keys.fresh()),
                        "a reversal"));
        assertThat(reversals.stream().filter(reply -> reply.status() == 201).count())
                .isEqualTo(1);
        assertThat(reversals.stream()
                        .filter(reply -> reply.status() != 201)
                        .map(Api.Reply::problem)
                        .distinct()
                        .toList())
                .containsOnly("entry-already-reversed");
        Invariants.hold(organization.id);
    }

    @Test
    void twoFoldersOfBalancesAtOnceFoldEachDeltaOnce() {
        TestOrg organization = TestOrg.create();
        UUID bank = organization.account("payout_bank");
        UUID capital = organization.account("capital");
        for (int index = 0; index < 200; index++) {
            organization.entry(bank, capital, 10 + index);
        }
        Concurrency.round("two folders of balances at once", 4, 4, number -> {
            Jobs.foldBalances();
            return null;
        });
        assertThat(TestApplication.jdbc()
                        .sql("""
                        SELECT count(*) FROM ledger.balance_deltas d JOIN ledger.balances b ON b.account_id = d.account_id
                        WHERE b.organization_id = :org""")
                        .param("org", organization.id)
                        .query(Long.class)
                        .single())
                .isZero();
        Invariants.hold(organization.id);
    }

    @Test
    void oneKeyWithTwoBodiesAtOnceIsDoneOnceAndTheOtherBodyIsAConflict() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        String key = Keys.fresh();
        Footprint before = Footprint.of(organization.id);
        List<Api.Reply> replies = Concurrency.round(
                "one key with two bodies at once",
                8,
                8,
                number -> Concurrency.noServerError(
                        api.post(
                                "/api/v1/entries",
                                TestOrg.entryBody(
                                        "Two bodies",
                                        organization.account("payout_bank"),
                                        wallet.accountId(),
                                        1_000 + number % 2),
                                key),
                        "a write"));
        assertThat(Footprint.of(organization.id).entries() - before.entries()).isEqualTo(1);
        long done = replies.stream().filter(reply -> reply.status() == 201).count();
        assertThat(replies.stream()
                        .filter(reply -> reply.status() == 422)
                        .map(Api.Reply::problem)
                        .distinct()
                        .toList())
                .containsOnly("idempotency-key-reused");
        assertThat(done
                        + replies.stream()
                                .filter(reply -> reply.status() == 422)
                                .count())
                .isEqualTo(8);
    }

    @Test
    void aKeyIsHonouredForItsLifetimeAndUsedAgainAfterItRunsANewWrite() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        String key = Keys.fresh();
        Object body =
                TestOrg.entryBody("A key's lifetime", organization.account("payout_bank"), wallet.accountId(), 7_000);
        Api.Reply first = api.post("/api/v1/entries", body, key).expect(201);
        TestApplication.CLOCK.advance(Duration.ofHours(24).minusSeconds(5));
        assertThat(api.post("/api/v1/entries", body, key).expect(201).id())
                .as("within its lifetime")
                .isEqualTo(first.id());
        TestApplication.CLOCK.advance(Duration.ofSeconds(10));
        Api.Reply after = api.post("/api/v1/entries", body, key).expect(201);
        assertThat(after.id())
                .as("after its lifetime the same key runs a new write")
                .isNotEqualTo(first.id());
        Invariants.hold(organization.id);
    }

    @Test
    void capturesCrossedBetweenTwoWalletsAtOnceMeetNoDeadlock() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet a = organization.wallet("customer");
        TestOrg.Wallet b = organization.wallet("customer");
        organization.fund(a, 10_000_000);
        organization.fund(b, 10_000_000);
        for (int round = 0; round < Concurrency.rounds(); round++) {
            List<UUID[]> pairs = new java.util.ArrayList<>();
            for (int index = 0; index < 20; index++) {
                pairs.add(new UUID[] {hold(api, a), hold(api, b)});
            }
            Concurrency.round("captures crossed between two wallets", 16, 40, number -> {
                UUID[] pair = pairs.get(number / 2);
                boolean fromA = number % 2 == 0;
                return Concurrency.noServerError(
                                api.post(
                                        "/api/v1/holds/" + pair[fromA ? 0 : 1] + "/capture",
                                        Map.of(
                                                "amount",
                                                100,
                                                "destinations",
                                                List.of(Map.of(
                                                        "accountId", (fromA ? b : a).accountId(), "amount", 100))),
                                        Keys.fresh()),
                                "a capture")
                        .expect(200);
            });
        }
        Invariants.hold(organization.id);
    }

    @Test
    void theRailsNoticeAndTheWorkersQuestionAtOnceCreditThePaymentOnce() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        String key = Scenario.mobileKey(api, wallet);
        for (int round = 0; round < Concurrency.rounds(); round++) {
            TestRailDesk.Transfer transfer = TestRailDesk.order(KeyType.MOBILE, key, 12_000 + round);
            TestRailDesk.deliver(transfer).expect(200);
            TestRailDesk.settleSilently(transfer);
            TestApplication.CLOCK.advance(Duration.ofMinutes(1));
            Concurrency.round("the rail's notice and the worker's question at once", 4, 4, number -> {
                if (number % 2 == 0) {
                    Jobs.resolveAwaitingPayments();
                } else {
                    Concurrency.noServerError(TestRailDesk.notice(transfer, "ACSC", null), "the notice");
                }
                return null;
            });
            UUID payment = Scenario.paymentOf(api, transfer);
            assertThat(TestApplication.jdbc()
                            .sql("""
                            SELECT count(*) FROM ledger.entries WHERE kind = 'incoming_payment' AND origin_id = :p""")
                            .param("p", payment)
                            .query(Long.class)
                            .single())
                    .isEqualTo(1);
        }
        Invariants.hold(organization.id);
    }

    @Test
    void aRefundAndAWholeReturnOfOnePaymentAtOnceLeaveOneOfThem() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        organization.fund(wallet, 1_000_000);
        String key = Scenario.mobileKey(api, wallet);
        for (int round = 0; round < Concurrency.rounds(); round++) {
            UUID payment = Scenario.pay(api, key, 100_000);
            List<Api.Reply> raced = Concurrency.round(
                    "a refund and a whole return at once",
                    2,
                    2,
                    number -> Concurrency.noServerError(
                            number == 0
                                    ? api.post(
                                            "/api/v1/payments/" + payment + "/refunds",
                                            Map.of("amount", 10_000, "reason", "goods_returned"),
                                            Keys.fresh())
                                    : api.post(
                                            "/api/v1/payments/" + payment + "/return",
                                            Map.of("reason", "requested_by_holder"),
                                            Keys.fresh()),
                            number == 0 ? "the refund" : "the return"));
            long done = raced.stream()
                    .filter(reply -> reply.status() == 200 || reply.status() == 201)
                    .count();
            assertThat(done)
                    .as("one of them, " + raced.stream().map(Api.Reply::problem).toList())
                    .isEqualTo(1);
        }
        Invariants.hold(organization.id);
    }

    @Test
    void twoExchangesWithTheBankAtOnceApplyEachFileOnce() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("merchant");
        api.put("/api/v1/wallets/" + wallet.id() + "/holder/document", Map.of("type", "nit", "number", "999000222-3"))
                .expect(200);
        organization.fund(wallet, 50_000_000);
        Scenario.mobileKey(api, wallet);
        String participant = TestApplication.bean(TestRail.class).participantOf(organization.id);
        UUID destination = api.post(
                        "/api/v1/wallets/" + wallet.id() + "/payout-destinations",
                        Map.of("bankCode", "9001", "accountType", "savings", "accountNumber", "1234567890"),
                        Keys.fresh())
                .expect(201)
                .id();
        for (int index = 0; index < 10; index++) {
            api.post(
                            "/api/v1/payouts",
                            Map.of("walletId", wallet.id(), "destinationId", destination, "amount", 100_000 + index),
                            Keys.fresh())
                    .expect(201);
        }
        api.post("/api/v1/payouts/batches", null).expect(201);
        Jobs.exchangeWithTheBank();
        TestApplication.bean(TestBank.class).close(participant, Map.of());
        Concurrency.round("two exchanges with the bank at once", 4, 4, number -> {
            Jobs.exchangeWithTheBank();
            return null;
        });
        assertThat(TestApplication.jdbc()
                        .sql("""
                        SELECT count(*) FROM ledger.entries WHERE organization_id = :org AND kind = 'payout_settlement'""")
                        .param("org", organization.id)
                        .query(Long.class)
                        .single())
                .isEqualTo(10);
        Invariants.hold(organization.id);
    }

    @Test
    void twoReconcilersOfOneOrganizationAtOnceOpenEachDifferenceOnce() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        String key = Scenario.mobileKey(api, wallet);
        for (int index = 0; index < 4; index++) {
            Scenario.pay(api, key, 10_000 + index);
        }
        TestEvents.publish();
        String participant = TestApplication.bean(TestRail.class).participantOf(organization.id);
        SettlementDay day = SettlementDay.of(participant);
        day.omit(0);
        day.addPhantom(9_999);
        day.publish();
        api.post("/api/v1/reconciliation/mailbox/read", null).expect(200);
        TestEvents.publish();
        TestApplication.CLOCK.advance(Duration.ofSeconds(6));
        Concurrency.round("two reconcilers of one organization at once", 4, 4, number -> {
            Jobs.reconcile();
            return null;
        });
        assertThat(TestApplication.jdbc()
                        .sql("""
                        SELECT count(*) FROM reconciliation.differences WHERE organization_id = :org""")
                        .param("org", organization.id)
                        .query(Long.class)
                        .single())
                .isEqualTo(2);
        Invariants.hold(organization.id);
    }

    @Test
    void aMembersTokenStopsWorkingWhenTheMemberIsRemoved() {
        TestOrg organization = TestOrg.create();
        TestOrg.Person admin = organization.memberPerson(Role.ADMIN);
        Api.Reply created = admin.session()
                .in(organization.id)
                .post(
                        "/api/v1/organization/tokens",
                        Map.of("name", "the admin's token", "scopes", List.of("entries.view")))
                .expect(201);
        Api token = Api.token(created.string("/secret"), organization.id);
        token.get("/api/v1/entries?limit=1").expect(200);
        organization
                .owner()
                .delete("/api/v1/organization/members/" + admin.userId())
                .expect(204);
        assertThat(token.get("/api/v1/entries?limit=1").status())
                .as("the removed member's token")
                .isEqualTo(401);
    }

    @Test
    void twoEvaluationsOfTheInvariantsAtOnceRunOneAndTellTheOtherItIsBusy() {
        TestOrg organization = TestOrg.create();
        organization.fund(organization.wallet("customer"), 1_000);
        InvariantEvaluator evaluator = TestApplication.bean(InvariantEvaluator.class);
        List<InvariantEvaluator.Attempt> attempts = Concurrency.round(
                "two evaluations of the invariants at once",
                4,
                4,
                number -> evaluator.evaluate(organization.id, InvariantEvaluator.Trigger.REQUEST));
        assertThat(attempts.stream()
                        .filter(InvariantEvaluator.Done.class::isInstance)
                        .count())
                .isGreaterThanOrEqualTo(1);
        assertThat(attempts)
                .allMatch(attempt ->
                        attempt instanceof InvariantEvaluator.Done || attempt instanceof InvariantEvaluator.Busy);
        assertThat(attempts.stream()
                        .filter(InvariantEvaluator.Done.class::isInstance)
                        .map(InvariantEvaluator.Done.class::cast)
                        .anyMatch(InvariantEvaluator.Done::failing))
                .isFalse();
    }

    @Test
    void aSessionEndsAtItsLimitsAndAWriteWithoutItsCsrfTokenIsRefused() {
        TestOrg organization = TestOrg.create();
        Api owner = organization.owner();
        owner.get("/api/v1/me").expect(200);
        TestApplication.CLOCK.advance(Duration.ofHours(2).plusMinutes(1));
        assertThat(owner.get("/api/v1/me").status()).as("idle past its limit").isEqualTo(401);
        TestOrg other = TestOrg.create();
        Api busy = other.owner();
        for (int hour = 0; hour < 12; hour++) {
            TestApplication.CLOCK.advance(Duration.ofMinutes(59));
            busy.get("/api/v1/me").expect(200);
        }
        TestApplication.CLOCK.advance(Duration.ofMinutes(60));
        assertThat(busy.get("/api/v1/me").status())
                .as("used all along, past its absolute limit")
                .isEqualTo(401);
        TestOrg third = TestOrg.create();
        Api session = third.owner();
        Api.Reply wrong = session.request("PATCH", "/api/v1/organization")
                .body(Map.of("name", "Renamed"))
                .header("X-XSRF-TOKEN", "not-the-token")
                .send();
        assertThat(wrong.status()).as("a wrong CSRF token → " + wrong.text()).isEqualTo(403);
        Api.Reply missing = session.request("PATCH", "/api/v1/organization")
                .body(Map.of("name", "Renamed"))
                .without("X-XSRF-TOKEN")
                .send();
        assertThat(missing.status()).as("no CSRF token → " + missing.text()).isEqualTo(403);
        assertThat(session.get("/api/v1/organization").expect(200).string("/name"))
                .as("nothing renamed")
                .isNotEqualTo("Renamed");
    }

    /**
     * The panel reads the CSRF token when it builds a write, and the browser sends the cookie it holds when the write
     * leaves: a write built while another request of the same session was on its way carries the token read before that
     * answer arrived. Every answer replaced the token, so such a write was refused (403) when two requests of one session
     * met; the token now changes only when a session begins or ends (ADR 139).
     */
    @Test
    void aWriteBuiltBeforeAnotherAnswerOfItsSessionArrivedStillCarriesItsToken() {
        TestOrg organization = TestOrg.create();
        Api owner = organization.owner();
        String token = owner.cookie("XSRF-TOKEN");
        assertThat(token).as("the session's CSRF token").isNotBlank();
        for (Api.Reply answer : List.of(
                owner.get("/api/v1/organization").expect(200),
                owner.post("/api/v1/invariants/evaluations", null).expect(200))) {
            assertThat(answer.headers().allValues("Set-Cookie"))
                    .as("an answer leaves the CSRF token as it is")
                    .noneMatch(cookie -> cookie.startsWith("XSRF-TOKEN="));
        }
        assertThat(owner.cookie("XSRF-TOKEN")).isEqualTo(token);
        Api.Reply late = owner.request("PATCH", "/api/v1/organization")
                .body(Map.of("name", "Renamed later"))
                .header("X-XSRF-TOKEN", token)
                .send();
        assertThat(late.status())
                .as("a write with the token read before the other answers → " + late.text())
                .isEqualTo(200);
        owner.post("/api/v1/auth/logout", null).expect(204);
        assertThat(owner.cookie("XSRF-TOKEN"))
                .as("signing out takes the token away")
                .isNull();
    }

    @Test
    void aPriceChangedWhilePaymentsArriveChargesEachPaymentTheVersionInForceWhenItIsCredited() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet merchant = organization.wallet("merchant");
        String key = Scenario.mobileKey(api, merchant);
        Map<String, Object> fee = new HashMap<>();
        fee.put("rate", 1000);
        fee.put("fixedAmount", 0);
        api.post("/api/v1/pricing/fee", fee, Keys.fresh()).expect(201);
        Concurrency.round("a price changed while payments arrive", 12, 40, number -> {
            if (number == 20) {
                Map<String, Object> changed = new HashMap<>();
                changed.put("rate", 2000);
                changed.put("fixedAmount", 0);
                return Concurrency.noServerError(api.post("/api/v1/pricing/fee", changed, Keys.fresh()), "the change")
                        .expect(201);
            }
            Scenario.pay(api, key, 100_000);
            return null;
        });
        List<String> wrong = TestApplication.jdbc()
                .sql("""
                        SELECT c.payment_id::text FROM pricing.payment_charges c
                        JOIN pricing.payment_charge_lines l ON l.payment_id = c.payment_id AND l.concept = 'fee'
                        JOIN pricing.fee_tariffs t ON t.id = l.fee_tariff_id
                        WHERE c.organization_id = :org AND (t.effective_from > c.credited_at OR EXISTS (
                            SELECT 1 FROM pricing.fee_tariffs later WHERE later.organization_id = c.organization_id
                            AND later.wallet_id IS NULL AND later.effective_from > t.effective_from
                            AND later.effective_from <= c.credited_at))""")
                .param("org", organization.id)
                .query(String.class)
                .list();
        assertThat(wrong)
                .as("payments charged with a version not in force when they were credited")
                .isEmpty();
        Invariants.hold(organization.id);
    }

    /**
     * Two retries of one key registration, sent with its Idempotency-Key after the first attempt was left half-done,
     * find nothing of their own, and one of them registers the key a moment before the other writes it. The other meets
     * that key, active, and answers it, 201, as a replay would: never key-already-registered for the key its own request
     * registered. The test plays the first retry: it writes the key and activates it in a transaction that it holds open
     * until the second retry waits for it, as the rail's directory already lists it.
     */
    @Test
    void aRetryThatMeetsTheKeyItsTwinRegisteredAMomentBeforeAnswersIt() throws Exception {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        Scenario.mobileKey(api, wallet);
        TestRail rail = TestApplication.bean(TestRail.class);
        String participant = rail.participantOf(organization.id);
        String value = Synthetic.mobile();
        String requestKey = Keys.fresh();
        String accountCode = TestApplication.jdbc()
                .sql("SELECT code FROM accounts.accounts WHERE id = :id")
                .param("id", wallet.accountId())
                .query(String.class)
                .single();
        rail.registerKey(participant, KeyType.MOBILE, value, accountCode, "Twin retry", false);
        Instant now = TestApplication.CLOCK.instant().truncatedTo(ChronoUnit.MILLIS);
        UUID twin = Ids.newId(now);
        Api.Reply answer;
        try (ExecutorService thread = Executors.newSingleThreadExecutor();
                Connection blocker = TestDatabase.connect()) {
            blocker.setAutoCommit(false);
            try (PreparedStatement insert = blocker.prepareStatement("""
                    INSERT INTO payments.wallet_keys (id, organization_id, wallet_id, key_type, key_value, status,
                        request_key, created_at, created_by)
                    VALUES (?, ?, ?, 'mobile', ?, 'pending', ?, ?, ?)""")) {
                insert.setObject(1, twin);
                insert.setObject(2, organization.id);
                insert.setObject(3, wallet.id());
                insert.setString(4, value);
                insert.setString(5, requestKey);
                insert.setTimestamp(6, Timestamp.from(now));
                insert.setObject(7, organization.ownerId);
                insert.executeUpdate();
            }
            try (PreparedStatement activate = blocker.prepareStatement(
                    "UPDATE payments.wallet_keys SET status = 'active', activated_at = ? WHERE id = ?")) {
                activate.setTimestamp(1, Timestamp.from(now));
                activate.setObject(2, twin);
                activate.executeUpdate();
            }
            Future<Api.Reply> retry = thread.submit(() -> api.post(
                    "/api/v1/wallets/" + wallet.id() + "/payment-keys",
                    Map.of("type", "mobile", "value", value),
                    requestKey));
            Await.until(
                    "the retry waiting for the key its twin is writing",
                    Duration.ofSeconds(60),
                    () -> waitsFor(blocker));
            blocker.commit();
            answer = retry.get(2, TimeUnit.MINUTES);
        }
        assertThat(answer.status()).as("the retry → " + answer.text()).isEqualTo(201);
        assertThat(answer.id()).as("the key the retry answers").isEqualTo(twin);
        assertThat(answer.string("/status")).as("its status").isEqualTo("active");
        assertThat(TestApplication.jdbc()
                        .sql("""
                                SELECT count(*) FROM payments.wallet_keys
                                WHERE organization_id = :org AND key_value = :value AND status = 'active'""")
                        .param("org", organization.id)
                        .param("value", value)
                        .query(Long.class)
                        .single())
                .as("active keys of the value")
                .isEqualTo(1L);
        assertThat(rail.resolve(KeyType.MOBILE, value).map(TestRail.DirectoryEntry::participantId))
                .as("the key in the rail's directory")
                .contains(participant);
        Invariants.hold(organization.id);
    }

    /** Whether another session waits for the transaction this connection holds open. */
    private static boolean waitsFor(Connection blocker) {
        try (Statement query = blocker.createStatement();
                ResultSet row = query.executeQuery("""
                        SELECT count(*) FROM pg_locks waiting
                        WHERE NOT waiting.granted AND waiting.locktype = 'transactionid'
                            AND waiting.transactionid = (SELECT own.transactionid FROM pg_locks own
                                WHERE own.pid = pg_backend_pid() AND own.locktype = 'transactionid' AND own.granted)""")) {
            row.next();
            return row.getLong(1) > 0;
        } catch (SQLException failed) {
            throw new IllegalStateException("The locks could not be read", failed);
        }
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
                                "Crossed",
                                "expiresIn",
                                3600),
                        Keys.fresh())
                .expect(201)
                .id();
    }
}
