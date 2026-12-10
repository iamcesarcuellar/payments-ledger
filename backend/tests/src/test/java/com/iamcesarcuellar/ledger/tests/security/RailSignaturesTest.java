package com.iamcesarcuellar.ledger.tests.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.payments.KeyType;
import com.iamcesarcuellar.ledger.payments.rail.simulator.RailProperties;
import com.iamcesarcuellar.ledger.payments.rail.simulator.RailSignatures;
import com.iamcesarcuellar.ledger.testing.Api;
import com.iamcesarcuellar.ledger.testing.Scenario;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import com.iamcesarcuellar.ledger.testing.TestRail;
import com.iamcesarcuellar.ledger.testing.TestRailDesk;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * A message of the rail reaches the ledger only signed by a participant the ledger knows, with that participant's own
 * key, over the message as it came, and within the window of now (ADR 42, 174). A known participant's transfer signed
 * with another key, sent with a body other than the one signed, or signed before or after the window is refused as
 * rail-signature-invalid and credits nothing; the same transfer signed as the rail signs it now is accepted, so each
 * refusal is the signature's or the window's, and goes if its check goes.
 */
@Tag("security")
class RailSignaturesTest {

    private static final String PATH = "/rail/v1/transfers";

    @Test
    void aKnownParticipantsTransferIsRefusedWithAnotherKeyAnotherBodyOrOutsideTheWindow() {
        TestOrg organization = TestOrg.create();
        Api api = organization.api();
        String value = Scenario.mobileKey(api, organization.wallet("customer"));
        byte[] key =
                RailSignatures.keyBytes(TestApplication.bean(TestRail.class).signingKeyOf(organization.id));
        Duration window = TestApplication.bean(RailProperties.class).signatureWindow();
        TestRailDesk.Transfer transfer = TestRailDesk.order(KeyType.MOBILE, value, 12_345);
        String participant = transfer.participantId();
        byte[] body = TestRailDesk.message(transfer);

        refused(
                TestRailDesk.postAsStranger(participant, PATH, body),
                "signed with a key that is not the participant's");
        RailSignatures.Signature now =
                signer(key, window, TestApplication.CLOCK).signRequest(participant, "POST", PATH, body);
        refused(
                TestRailDesk.send(PATH, TestRailDesk.message(transfer.withAmount(99_999)), now),
                "another body under the participant's signature");
        Instant present = TestApplication.CLOCK.instant();
        for (Instant signedAt : List.of(
                present.minus(window).minusSeconds(5), present.plus(window).plusSeconds(5))) {
            RailSignatures.Signature outside = signer(key, window, Clock.fixed(signedAt, ZoneOffset.UTC))
                    .signRequest(participant, "POST", PATH, body);
            refused(TestRailDesk.send(PATH, body, outside), "signed at " + signedAt + ", outside the window");
        }
        assertThat(payments(organization.id))
                .as("payments the refused messages recorded")
                .isZero();

        Api.Reply accepted = TestRailDesk.deliver(transfer);
        assertThat(accepted.status())
                .as("the same transfer, signed now → " + accepted.text())
                .isEqualTo(200);
        assertThat(TestRailDesk.decision(accepted)).isEqualTo("ACCP");
        assertThat(payments(organization.id)).as("the payment it recorded").isEqualTo(1);
    }

    private static RailSignatures signer(byte[] key, Duration window, Clock clock) {
        return new RailSignatures(participant -> Optional.of(key.clone()), window, clock);
    }

    private static void refused(Api.Reply reply, String what) {
        assertThat(reply.status()).as(what + " → " + reply.text()).isEqualTo(401);
        assertThat(reply.problem()).as(what).isEqualTo("rail-signature-invalid");
        // Every 401 names the scheme it takes (ADR 295): here, a participant's signature.
        assertThat(reply.headers().firstValue("WWW-Authenticate")).as(what).hasValue("Rail-Signature realm=\"rail\"");
    }

    private static long payments(UUID organizationId) {
        return TestApplication.jdbc()
                .sql("SELECT count(*) FROM payments.incoming_payments WHERE organization_id = :org")
                .param("org", organizationId)
                .query(Long.class)
                .single();
    }
}
