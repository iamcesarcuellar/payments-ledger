package com.iamcesarcuellar.ledger.tests.edgecases;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Invariants;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The shortest way through the test application (ADR 130): an organization of its own, a wallet funded by an entry,
 * its balance through the API and its invariants. When it fails, nothing else of the run can be trusted.
 */
@Tag("edge-cases")
class StartTest {

    @Test
    void anOrganizationOfItsOwnTakesAnEntryAndKeepsItsInvariants() {
        TestOrg organization = TestOrg.create();
        TestOrg.Wallet wallet = organization.wallet("customer");
        organization.fund(wallet, 10_000);
        assertThat(organization
                        .api()
                        .get("/api/v1/wallets/" + wallet.id())
                        .expect(200)
                        .number("/account/balance/balance"))
                .isEqualTo(10_000);
        Invariants.hold(organization.id);
    }
}
