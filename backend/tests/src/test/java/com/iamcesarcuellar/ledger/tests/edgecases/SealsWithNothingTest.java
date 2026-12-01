package com.iamcesarcuellar.ledger.tests.edgecases;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Sealing an organization that has nothing to seal (ADR 106, 108): the call makes no seal and answers that nothing
 * waits; the chain then has a head at number 0, which the verification counts as a chain without seals and passes.
 */
@Tag("edge-cases")
class SealsWithNothingTest {

    @Test
    void sealingWithNothingToSealMakesNoSealAndTheVerificationOfAnEmptyChainPasses() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        Api.Reply sealed = api.post("/api/v1/seals", null).expect(200);
        assertThat(sealed.at("/created")).as("no seal").isEmpty();
        assertThat(sealed.number("/waitingEntries")).isZero();
        assertThat(api.get("/api/v1/seals/status").expect(200).number("/lastNumber"))
                .isZero();
        assertThat(TestApplication.jdbc()
                        .sql("SELECT count(*) FROM ledger.seals WHERE organization_id = :org")
                        .param("org", organization.id)
                        .query(Long.class)
                        .single())
                .isZero();
        Api.Reply verified = api.get("/api/v1/seals/verification").expect(200);
        assertThat(verified.text())
                .as("an empty chain verifies")
                .doesNotContain(
                        "seal_altered",
                        "chain_broken",
                        "entry_missing",
                        "entry_extra",
                        "entry_unplaced",
                        "head_mismatch",
                        "entry_changed",
                        "totals_changed");
    }
}
