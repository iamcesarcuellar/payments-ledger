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
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Several sealers while entries arrive (ADR 106): people sealing through the API and the worker's job at once,
 * while other threads record entries. Every entry ends in one seal and only one, the seals' numbers follow one another
 * from 1 with no gap, and the verification passes.
 */
@Tag("concurrency")
class SealersConcurrencyTest {

    @Test
    void sealersAtOnceWhileEntriesArrivePutEachEntryInOneSeal() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet wallet = organization.wallet("customer");
        UUID bank = organization.account("payout_bank");
        int threads = Concurrency.threads(16, 32);
        int operations = TestRun.scaled(300, 1500);
        for (int round = 1; round <= Concurrency.rounds(); round++) {
            Concurrency.round("sealers while entries arrive", threads, operations, number -> {
                switch (number % 5) {
                    case 0 -> Concurrency.noServerError(api.post("/api/v1/seals", null), "a seal");
                    case 1 -> Jobs.seal();
                    default ->
                        Concurrency.noServerError(
                                        api.post(
                                                "/api/v1/entries",
                                                TestOrg.entryBody(
                                                        "Sealed later", bank, wallet.accountId(), 100 + number),
                                                Keys.fresh()),
                                        "an entry")
                                .expect(201);
                }
                return null;
            });
            api.post("/api/v1/seals", null).expect(200);
            var jdbc = TestApplication.jdbc();
            assertThat(jdbc.sql("""
                            SELECT count(*) FROM ledger.entries e WHERE e.organization_id = :org
                            AND NOT EXISTS (SELECT 1 FROM ledger.sealed_entries s WHERE s.entry_id = e.id)""")
                            .param("org", organization.id)
                            .query(Long.class)
                            .single())
                    .as("entries in no seal")
                    .isZero();
            List<Long> numbers = jdbc.sql(
                            "SELECT number FROM ledger.seals WHERE organization_id = :org ORDER BY number")
                    .param("org", organization.id)
                    .query(Long.class)
                    .list();
            for (int index = 0; index < numbers.size(); index++) {
                assertThat(numbers.get(index))
                        .as("the seals' numbers follow one another")
                        .isEqualTo(index + 1L);
            }
            assertThat(jdbc.sql("""
                            SELECT count(*) - count(DISTINCT entry_id) FROM ledger.sealed_entries WHERE organization_id = :org""")
                            .param("org", organization.id)
                            .query(Long.class)
                            .single())
                    .as("entries in two seals")
                    .isZero();
            assertThat(api.get("/api/v1/seals/verification")
                            .expect(200)
                            .at("/intact")
                            .asBoolean())
                    .as("the chain verifies")
                    .isTrue();
            Invariants.hold(organization.id);
        }
    }
}
