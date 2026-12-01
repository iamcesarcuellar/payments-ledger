package com.iamcesarcuellar.ledger.tests.concurrency;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Concurrency;
import com.iamcesarcuellar.ledger.testing.Invariants;
import com.iamcesarcuellar.ledger.testing.Jobs;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A contested hold (ADR 28 to 30): captures and releases at once before its expiry, and releases, captures and the
 * expiry job (run by several threads, as two workers would) at the very instant of its expiry, leave one resolution. A
 * hold has no cancellation of its own: releasing it is how it is cancelled, and the system's release at its expiry is the
 * other way it ends. Every other contender is refused; the money it held comes back once, or leaves once if captured.
 */
@Tag("concurrency")
class ContestedHoldConcurrencyTest {

    @AfterEach
    void resume() {
        TestApplication.CLOCK.resume();
    }

    @Test
    void capturesReleasesAndTheExpiryAtOnceLeaveOneResolution() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        TestOrg.Wallet merchant = organization.wallet("merchant");
        organization.fund(wallet, 100_000_000L);
        int threads = Concurrency.threads(24, 48);
        for (int round = 1; round <= Concurrency.rounds(); round++) {
            long balanceBefore = balance(api, wallet);
            UUID hold = place(api, wallet, 10_000, 3600);
            List<Api.Reply> replies = Concurrency.round(
                    "a contested hold, before its expiry",
                    threads,
                    threads,
                    number -> Concurrency.noServerError(
                            number % 2 == 0
                                    ? api.post(
                                            "/api/v1/holds/" + hold + "/capture",
                                            Map.of(
                                                    "amount",
                                                    1 + number * 100L,
                                                    "destinations",
                                                    List.of(Map.of(
                                                            "accountId",
                                                            merchant.accountId(),
                                                            "amount",
                                                            1 + number * 100L))),
                                            Keys.fresh())
                                    : api.post("/api/v1/holds/" + hold + "/release", null),
                            "a contender"));
            String status = api.get("/api/v1/holds/" + hold).expect(200).string("/status");
            long captures = 0;
            for (int number = 0; number < replies.size(); number++) {
                Api.Reply reply = replies.get(number);
                boolean capture = number % 2 == 0;
                if (capture && reply.status() == 200) {
                    captures++;
                    assertThat(balance(api, wallet))
                            .as("one capture took its amount")
                            .isEqualTo(balanceBefore - (1 + number * 100L));
                } else if (capture || !status.equals("released")) {
                    assertThat(reply.status())
                            .as("a contender that lost → " + reply.text())
                            .isEqualTo(409);
                }
            }
            assertThat(status).isIn("captured", "released");
            assertThat(captures).as("captures that won").isEqualTo(status.equals("captured") ? 1 : 0);
            assertThat(captureEntries(hold)).isEqualTo(captures);
            assertThat(held(api, wallet))
                    .as("nothing of the hold is still held")
                    .isZero();

            UUID expiring = place(api, wallet, 20_000, 60);
            Instant expiry = Instant.parse(
                    api.get("/api/v1/holds/" + expiring).expect(200).string("/expiresAt"));
            TestApplication.CLOCK.freezeAt(expiry);
            long before = balance(api, wallet);
            List<Api.Reply> atExpiry =
                    Concurrency.round("a contested hold, at the instant of its expiry", threads, threads, number -> {
                        if (number % 4 == 0) {
                            Jobs.expireHolds();
                            return null;
                        }
                        return Concurrency.noServerError(
                                number % 2 == 1
                                        ? api.post("/api/v1/holds/" + expiring + "/release", null)
                                        : api.post(
                                                "/api/v1/holds/" + expiring + "/capture",
                                                Map.of(
                                                        "amount",
                                                        5,
                                                        "destinations",
                                                        List.of(Map.of(
                                                                "accountId", merchant.accountId(), "amount", 5))),
                                                Keys.fresh()),
                                "a contender at the expiry");
                    });
            TestApplication.CLOCK.resume();
            String ended = api.get("/api/v1/holds/" + expiring).expect(200).string("/status");
            assertThat(ended).as("one resolution at the expiry").isIn("released", "expired");
            for (int number = 0; number < atExpiry.size(); number++) {
                if (number % 4 == 2) {
                    assertThat(atExpiry.get(number).status())
                            .as("a capture at its expiry is refused")
                            .isEqualTo(409);
                }
            }
            assertThat(balance(api, wallet)).as("an ended hold moved no money").isEqualTo(before);
            assertThat(held(api, wallet)).as("what it held came back once").isZero();
            Invariants.hold(organization.id);
        }
    }

    private static UUID place(Api api, TestOrg.Wallet wallet, long amount, int seconds) {
        return api.post(
                        "/api/v1/holds",
                        Map.of(
                                "accountId",
                                wallet.accountId(),
                                "amount",
                                amount,
                                "currency",
                                "COP",
                                "description",
                                "Contested hold",
                                "expiresIn",
                                seconds),
                        Keys.fresh())
                .expect(201)
                .id();
    }

    private static long balance(Api api, TestOrg.Wallet wallet) {
        return api.get("/api/v1/accounts/" + wallet.accountId()).expect(200).number("/balance/balance");
    }

    private static long held(Api api, TestOrg.Wallet wallet) {
        return api.get("/api/v1/accounts/" + wallet.accountId()).expect(200).number("/balance/held");
    }

    private static long captureEntries(UUID hold) {
        return TestApplication.jdbc()
                .sql("SELECT count(*) FROM ledger.entries WHERE kind = 'hold_capture' AND origin_id = :hold")
                .param("hold", hold)
                .query(Long.class)
                .single();
    }
}
