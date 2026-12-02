package com.iamcesarcuellar.ledger.tests.concurrency;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Concurrency;
import com.iamcesarcuellar.ledger.testing.Invariants;
import com.iamcesarcuellar.ledger.testing.Jobs;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import com.iamcesarcuellar.ledger.testing.TestRun;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The cut of the payout batches (ADR 61, 72): the scheduled cutoff and the cut by hand at once, while payouts are
 * requested and cancelled. Each payout ends in one batch at most (none if it was cancelled first), every batch holds what
 * it declares, and the batches' numbers follow one another.
 */
@Tag("concurrency")
class BatchCutConcurrencyTest {

    @Test
    void theCutoffAndTheCutByHandAtOnceLeaveEachPayoutInOneBatch() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("merchant");
        api.put("/api/v1/wallets/" + wallet.id() + "/holder/document", Map.of("type", "nit", "number", "999000222-3"))
                .expect(200);
        organization.fund(wallet, 9_000_000_000L);
        UUID destination = api.post(
                        "/api/v1/wallets/" + wallet.id() + "/payout-destinations",
                        Map.of("bankCode", "9001", "accountType", "savings", "accountNumber", "1234567890"),
                        Keys.fresh())
                .expect(201)
                .id();
        var jdbc = TestApplication.jdbc();
        int threads = Concurrency.threads(16, 32);
        int operations = TestRun.scaled(160, 800);
        for (int round = 1; round <= Concurrency.rounds(); round++) {
            List<UUID> requested =
                    Concurrency.round("the cutoff and the cut by hand at once", threads, operations, number -> {
                        return switch (number % 8) {
                            case 0 -> {
                                Jobs.cutPayoutBatches();
                                yield null;
                            }
                            case 1 -> {
                                Concurrency.noServerError(api.post("/api/v1/payouts/batches", null), "a cut by hand");
                                yield null;
                            }
                            default -> {
                                Api.Reply payout = Concurrency.noServerError(
                                                api.post(
                                                        "/api/v1/payouts",
                                                        Map.of(
                                                                "walletId",
                                                                wallet.id(),
                                                                "destinationId",
                                                                destination,
                                                                "amount",
                                                                100_000L + number),
                                                        Keys.fresh()),
                                                "a payout")
                                        .expect(201);
                                if (number % 8 == 7) {
                                    Concurrency.noServerError(
                                            api.post("/api/v1/payouts/" + payout.id() + "/cancel", null),
                                            "a cancellation");
                                }
                                yield payout.id();
                            }
                        };
                    });
            api.post("/api/v1/payouts/batches", null);
            assertThat(jdbc.sql("""
                            SELECT count(*) FROM payouts.payouts WHERE organization_id = :org AND status = 'cancelled'
                            AND batch_id IS NOT NULL""")
                            .param("org", organization.id)
                            .query(Long.class)
                            .single())
                    .as("cancelled payouts in a batch")
                    .isZero();
            for (UUID payout : requested) {
                if (payout == null) {
                    continue;
                }
                String status = jdbc.sql("SELECT status FROM payouts.payouts WHERE id = :id")
                        .param("id", payout)
                        .query(String.class)
                        .single();
                assertThat(status).as("payout " + payout).isIn("batched", "cancelled");
            }
            assertThat(jdbc.sql("""
                            SELECT count(*) FROM payouts.batches b WHERE b.organization_id = :org
                            AND b.payout_count <> (SELECT count(*) FROM payouts.payouts p WHERE p.batch_id = b.id)""")
                            .param("org", organization.id)
                            .query(Long.class)
                            .single())
                    .as("batches that hold what they declare")
                    .isZero();
            List<Integer> numbers = jdbc.sql(
                            "SELECT number FROM payouts.batches WHERE organization_id = :org ORDER BY number")
                    .param("org", organization.id)
                    .query(Integer.class)
                    .list();
            for (int index = 0; index < numbers.size(); index++) {
                assertThat(numbers.get(index))
                        .as("the batches' numbers follow one another")
                        .isEqualTo(index + 1);
            }
            Invariants.hold(organization.id);
        }
    }
}
