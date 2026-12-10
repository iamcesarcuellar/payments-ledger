package com.iamcesarcuellar.ledger.tests.edgecases;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A period [from, to) that does not start before it ends, on every list and report that takes one (ADR 141): each one
 * refuses it with the same problem, on {@code to}, instead of answering an empty page.
 */
@Tag("edge-cases")
class PeriodsTest {

    private static final String DETAIL = "The end of the period comes after its start.";

    /** A period that ends where it starts, or before, is refused by every list and report with one problem. */
    @Test
    void aPeriodThatDoesNotStartBeforeItEndsIsRefusedByEveryListAndReportWithOneProblem() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet merchant = organization.wallet("merchant");
        Instant start =
                TestApplication.CLOCK.instant().minus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
        List<String> periods =
                List.of("from=" + start + "&to=" + start, "from=" + start + "&to=" + start.minus(1, ChronoUnit.HOURS));
        List<String> paths = List.of(
                "/api/v1/entries?",
                "/api/v1/payments?",
                "/api/v1/payouts?",
                "/api/v1/accounts/" + merchant.accountId() + "/movements?",
                "/api/v1/accounts/" + merchant.accountId() + "/movements/summary?",
                "/api/v1/reports/statement?walletId=" + merchant.id() + "&",
                "/api/v1/reports/statement.csv?walletId=" + merchant.id() + "&",
                "/api/v1/reports/trial-balance?currency=COP&",
                "/api/v1/reports/trial-balance.csv?currency=COP&",
                "/api/v1/reports/merchant-settlement?walletId=" + merchant.id() + "&",
                "/api/v1/reports/merchant-settlement.csv?walletId=" + merchant.id() + "&");
        List<String> answered = new ArrayList<>();
        for (String path : paths) {
            for (String period : periods) {
                Api.Reply reply = api.get(path + period);
                answered.add(path + period + " -> " + reply.status() + " " + reply.problem() + " "
                        + reply.string("/parameter") + " " + reply.string("/detail"));
            }
        }
        assertThat(answered).allSatisfy(line -> assertThat(line).endsWith(" -> 400 invalid-parameter to " + DETAIL));
    }

    /**
     * The summary of movements, whose end is now when it gives none, refuses a start that is not before now, and names the
     * start, the parameter the request sent (ADR 295); before, it named `to`, which the request did not send.
     */
    @Test
    void aSummaryOfMovementsWithoutAnEndRefusesAStartThatIsNotBeforeNow() {
        TestOrg organization = TestOrg.create();
        TestOrg.Wallet customer = organization.wallet("customer");
        Instant later =
                TestApplication.CLOCK.instant().plus(1, ChronoUnit.HOURS).truncatedTo(ChronoUnit.SECONDS);
        Api.Reply reply = organization
                .api()
                .get("/api/v1/accounts/" + customer.accountId() + "/movements/summary?from=" + later)
                .expect(400);
        assertThat(reply.problem()).isEqualTo("invalid-parameter");
        assertThat(reply.string("/parameter")).isEqualTo("from");
        assertThat(reply.string("/detail"))
                .isEqualTo("The period starts at or after the present, where it ends when no end is given.");
    }
}
