package com.iamcesarcuellar.ledger.tests.concurrency;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.ledger.EntryKind;
import com.iamcesarcuellar.ledger.ledger.Ledger;
import com.iamcesarcuellar.ledger.ledger.NewEntry;
import com.iamcesarcuellar.ledger.ledger.NewLine;
import com.iamcesarcuellar.ledger.ledger.Side;
import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Invariants;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The system accounts, the rail's clearing account and the fees' income among them, are shared by every operation of an
 * organization: they carry no balance constraint, so an entry takes no lock on them and leaves a delta (ADR 22). An entry
 * over them never waits for another one's transaction: here a first entry over the clearing account and the fees' income
 * keeps its transaction open while a second entry over the same two accounts goes through the API, and the second is
 * answered without waiting for the first to end. Were either account locked by an entry, or updated in place, the second
 * would wait on its row until the first committed.
 */
@Tag("concurrency")
class HotAccountsConcurrencyTest {

    @Test
    void anEntryOnTheSystemAccountsNeverWaitsForAnotherOnesTransaction() throws Exception {
        TestOrg organization = TestOrg.create();
        UUID clearing = organization.account("rail_clearing");
        UUID fees = organization.account("fee_income");
        Ledger ledger = TestApplication.bean(Ledger.class);
        TransactionTemplate transactions =
                new TransactionTemplate(TestApplication.bean(PlatformTransactionManager.class));
        CountDownLatch recorded = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        try (ExecutorService threads = Executors.newFixedThreadPool(2)) {
            Future<?> first = threads.submit(() -> transactions.executeWithoutResult(status -> {
                ledger.record(new NewEntry(
                        organization.id,
                        EntryKind.MANUAL,
                        "An entry whose transaction stays open",
                        organization.ownerId,
                        null,
                        List.of(
                                new NewLine(clearing, Side.DEBIT, 700, "COP"),
                                new NewLine(fees, Side.CREDIT, 700, "COP"))));
                recorded.countDown();
                try {
                    release.await(60, TimeUnit.SECONDS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }));
            if (!recorded.await(30, TimeUnit.SECONDS)) {
                release.countDown();
                first.get(30, TimeUnit.SECONDS);
                throw new AssertionError("the first entry was not recorded in 30 s");
            }
            Future<Api.Reply> second = threads.submit(() -> organization
                    .api()
                    .post(
                            "/api/v1/entries",
                            TestOrg.entryBody("An entry on the same accounts meanwhile", clearing, fees, 300),
                            Keys.fresh()));
            Api.Reply answer;
            try {
                answer = second.get(20, TimeUnit.SECONDS);
            } catch (TimeoutException waited) {
                throw new AssertionError("the second entry waited for the first one's transaction to end", waited);
            } finally {
                release.countDown();
            }
            assertThat(answer.status()).as(answer.text()).isEqualTo(201);
            first.get(30, TimeUnit.SECONDS);
        }
        Api api = organization.api();
        assertThat(api.get("/api/v1/accounts/" + clearing).expect(200).number("/balance/balance"))
                .as("the clearing account, with both entries")
                .isEqualTo(1_000L);
        assertThat(api.get("/api/v1/accounts/" + fees).expect(200).number("/balance/balance"))
                .as("the fees' income, with both entries")
                .isEqualTo(1_000L);
        Invariants.hold(organization.id);
    }
}
