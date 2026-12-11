package com.iamcesarcuellar.ledger.common.events;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * An event is written in the transaction that writes its fact, so that both are kept or neither is (ADR 70). The outbox
 * refuses an event written outside a transaction, where it would be kept whatever became of its fact, and one written in
 * a transaction that only reads; and it keeps nothing of either.
 */
@Tag("edge-cases")
class OutboxTest {

    private static final String REFUSAL = "An event is written in the writing transaction of its fact";

    @Test
    void anEventIsWrittenOnlyInTheWritingTransactionOfItsFact() {
        TestOrg organization = TestOrg.create();
        Outbox outbox = TestApplication.bean(Outbox.class);
        UUID key = UUID.randomUUID();
        Map<String, Object> data = Map.of("note", "An event with no fact");
        long before = kept(organization.id);
        assertThatThrownBy(() -> outbox.append(EventCatalog.MOVEMENT_RECORDED, organization.id, key, data))
                .as("outside a transaction")
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(REFUSAL);
        TransactionTemplate reading = new TransactionTemplate(TestApplication.bean(PlatformTransactionManager.class));
        reading.setReadOnly(true);
        assertThatThrownBy(() -> reading.executeWithoutResult(
                        status -> outbox.append(EventCatalog.MOVEMENT_RECORDED, organization.id, key, data)))
                .as("in a transaction that only reads")
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(REFUSAL);
        assertThat(kept(organization.id)).as("events kept of the organization").isEqualTo(before);
    }

    private static long kept(UUID organizationId) {
        return TestApplication.jdbc()
                .sql("SELECT count(*) FROM common.outbox WHERE organization_id = :id")
                .param("id", organizationId)
                .query(Long.class)
                .single();
    }
}
