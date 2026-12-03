package com.iamcesarcuellar.ledger.tests.stack;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Await;
import com.iamcesarcuellar.ledger.testing.Keys;
import com.iamcesarcuellar.ledger.testing.StackScenario;
import com.iamcesarcuellar.ledger.testing.Synthetic;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import com.iamcesarcuellar.ledger.testing.UsedSecrets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The ledger with the simulated rail and bank away (ADR 143): make test-stack stops the simulator once this test has
 * enrolled its organization and left its mark, and starts it again after this test's own mark. Meanwhile the API answers
 * what needs them with its documented problems and changes nothing; once they are back, a key the rail never answered is
 * settled by the worker and the invariants hold.
 */
@Tag("stack-away")
class AwayTest {

    private static final Path MARKS =
            Path.of(System.getProperty("ledger.tests.marks", "/workspace/tests/target/stack"));

    @Test
    void withTheSimulatorAwayTheLedgerAnswersItsProblemsAndChangesNothing() throws Exception {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        TestOrg.Wallet merchant = FlowsTest.merchant(organization);
        StackScenario.mobileKey(api, merchant);
        StackScenario.participant(organization.id);
        Files.createDirectories(MARKS);
        Files.writeString(MARKS.resolve("away-ready"), organization.id.toString());
        Await.until(
                "the simulator stopped by make test-stack",
                Duration.ofMinutes(3),
                () -> Files.exists(MARKS.resolve("simulator-stopped")));
        try {
            Api.Reply banks = api.get("/api/v1/payouts/banks");
            assertThat(banks.status()).as(banks.text()).isEqualTo(503);
            assertThat(banks.problem()).isEqualTo("bank-unavailable");
            Api.Reply mailbox = api.post("/api/v1/reconciliation/mailbox/read", null);
            assertThat(mailbox.status()).as(mailbox.text()).isEqualTo(503);
            assertThat(mailbox.problem()).isEqualTo("rail-unavailable");
            Api.Reply key = api.post(
                    "/api/v1/wallets/" + merchant.id() + "/payment-keys",
                    Map.of("type", "mobile", "value", Synthetic.mobile()),
                    Keys.fresh());
            assertThat(key.status()).as(key.text()).isEqualTo(503);
            assertThat(key.problem()).isEqualTo("rail-unavailable");
            // The panel's console resolving a document key, through the web server, with the rail away: the web
            // server fails the request, and the check of the logs after the run looks for the document (ADR 179).
            String document = Synthetic.document();
            UsedSecrets.note(document);
            Api.Reply resolved =
                    Api.anonymous().get("/simulator/api/v1/directory/resolve?type=document&value=" + document);
            assertThat(resolved.status()).as(resolved.text()).isIn(502, 504);
        } finally {
            Files.writeString(MARKS.resolve("away-done"), "done");
        }
        Await.until("the simulator back", Duration.ofMinutes(3), () -> Files.exists(MARKS.resolve("simulator-back")));
        StackScenario.invariantsHold(organization.id);
    }
}
