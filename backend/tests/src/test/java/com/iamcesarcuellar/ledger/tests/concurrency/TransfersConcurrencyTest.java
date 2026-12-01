package com.iamcesarcuellar.ledger.tests.concurrency;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Concurrency;
import com.iamcesarcuellar.ledger.testing.Invariants;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import com.iamcesarcuellar.ledger.testing.TestRun;
import java.util.List;
import java.util.SplittableRandom;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Not a peso more, not a peso less: thousands of transfers at once between a few wallets, each sent again with its
 * key, some cut in the middle of their transaction on purpose and retried with the same key. Every transfer ends recorded
 * once or refused; the wallets end with exactly what the transfers that were recorded say; no wallet that may not go
 * negative is below zero; the ledger's total is zero; no transfer is recorded twice.
 */
@Tag("concurrency")
class TransfersConcurrencyTest {

    private static final int WALLETS = 5;
    private static final long FUNDS = 1_000_000L;

    /** What a transfer was and how it ended. */
    record Transfer(int from, int to, long amount, String key, int status, UUID entry) {}

    @Test
    void thousandsOfTransfersAtOnceLeaveExactBalancesAndNoTransferTwice() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        UUID[] wallets = new UUID[WALLETS];
        long[] expected = new long[WALLETS];
        for (int index = 0; index < WALLETS; index++) {
            wallets[index] = organization.wallet("customer").accountId();
            organization.entry(organization.account("payout_bank"), wallets[index], FUNDS);
            expected[index] = FUNDS;
        }
        int threads = Concurrency.threads(32, 64);
        int transfers = TestRun.scaled(2000, 10000);
        for (int round = 1; round <= Concurrency.rounds(); round++) {
            String prefix = "d1-" + UUID.randomUUID() + "-";
            long seed = TestRun.seed() + round;
            long entriesBefore = entries(organization.id);
            List<Transfer> results = Concurrency.round("transfers", threads, transfers, number -> {
                SplittableRandom random = new SplittableRandom(seed * 31 + number);
                int from = random.nextInt(WALLETS);
                int to = (from + 1 + random.nextInt(WALLETS - 1)) % WALLETS;
                long amount = 1 + random.nextLong(60_000);
                String key = prefix + number;
                Object body = TestOrg.entryBody("Transfer " + number, wallets[from], wallets[to], amount);
                Api.Reply first = null;
                int attempts = 1 + random.nextInt(3);
                boolean cut = random.nextInt(10) == 0;
                for (int attempt = 0; attempt < attempts || first == null; attempt++) {
                    Api.Request request =
                            api.request("POST", "/api/v1/entries").body(body).key(key);
                    boolean cutting = cut && attempt == 0;
                    if (cutting) {
                        request.cutAtStep(1 + random.nextInt(12));
                    }
                    Api.Reply reply = request.send();
                    if (reply.status() >= 500 && cutting) {
                        continue;
                    }
                    Concurrency.noServerError(reply, "transfer " + number);
                    assertThat(reply.status())
                            .as("transfer " + number + " → " + reply.text())
                            .isIn(201, 422);
                    if (first != null && first.status() == 201) {
                        // Once recorded, the key answers the same, byte for byte, however often it is sent.
                        assertThat(reply.status()).isEqualTo(201);
                        assertThat(reply.bytes())
                                .as("the same key answers the same")
                                .isEqualTo(first.bytes());
                    } else {
                        // A refusal keeps no key (ADR 24): sent again, the transfer runs again and may now be recorded.
                        first = reply;
                    }
                }
                return new Transfer(from, to, amount, key, first.status(), first.status() == 201 ? first.id() : null);
            });
            long recorded = results.stream()
                    .filter(transfer -> transfer.status() == 201)
                    .count();
            assertThat(results.stream()
                            .filter(transfer -> transfer.status() == 201)
                            .map(Transfer::entry)
                            .distinct()
                            .count())
                    .as("every recorded transfer is one entry of its own")
                    .isEqualTo(recorded);
            assertThat(entries(organization.id) - entriesBefore)
                    .as("entries recorded in round " + round + " of " + transfers
                            + ": one per recorded transfer, none twice")
                    .isEqualTo(recorded);
            for (Transfer transfer : results) {
                if (transfer.status() == 201) {
                    expected[transfer.from()] -= transfer.amount();
                    expected[transfer.to()] += transfer.amount();
                }
            }
            for (int index = 0; index < WALLETS; index++) {
                long balance = api.get("/api/v1/accounts/" + wallets[index])
                        .expect(200)
                        .number("/balance/balance");
                assertThat(balance)
                        .as("wallet " + index + " after round " + round)
                        .isEqualTo(expected[index])
                        .isNotNegative();
            }
            long total = 0;
            for (long balance : expected) {
                total += balance;
            }
            assertThat(total)
                    .as("no money appeared or vanished between the wallets")
                    .isEqualTo(WALLETS * FUNDS);
            Invariants.hold(organization.id);
        }
    }

    private static long entries(UUID organizationId) {
        return TestApplication.jdbc()
                .sql("SELECT count(*) FROM ledger.entries WHERE organization_id = :org")
                .param("org", organizationId)
                .query(Long.class)
                .single();
    }
}
