package com.iamcesarcuellar.ledger.common.database;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.BatchUpdateException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;

/**
 * Which rule refused a statement is read from PostgreSQL's own report (ADR 206), wherever the driver left it: as the
 * cause, deeper in the causes, or as the next exception of a batch. Without a report nobody is named, so no handler takes
 * a refusal it cannot tell for its own. The simulated bank's desk and the bank's exchange ask through it, as the API's
 * services do.
 */
@Tag("unit")
class DatabaseRefusalsTest {

    private static PSQLException refusedBy(String constraint) {
        return new PSQLException(
                new ServerErrorMessage("SERROR\0C23505\0Mduplicate key value violates unique constraint\0n" + constraint
                        + "\0DKey (reference)=(SYN-1) already exists.\0"));
    }

    @Test
    void theConstraintIsReadFromTheReportWhereverTheDriverLeftIt() {
        DuplicateKeyException direct = new DuplicateKeyException("refused", refusedBy("deposits_reference_unique"));
        assertThat(DatabaseRefusals.constraint(direct)).isEqualTo("deposits_reference_unique");
        assertThat(DatabaseRefusals.by(direct, "deposits_reference_unique")).isTrue();
        assertThat(DatabaseRefusals.by(direct, "files_received_once")).isFalse();

        DataIntegrityViolationException deeper = new DataIntegrityViolationException(
                "refused", new IllegalStateException("wrapped", refusedBy("users_email_key")));
        assertThat(DatabaseRefusals.by(deeper, "users_email_key")).isTrue();

        BatchUpdateException batch = new BatchUpdateException("batch refused", new int[0]);
        batch.setNextException(refusedBy("bank_files_one_applied"));
        DuplicateKeyException inBatch = new DuplicateKeyException("refused", batch);
        assertThat(DatabaseRefusals.constraint(inBatch)).isEqualTo("bank_files_one_applied");
        assertThat(DatabaseRefusals.detail(inBatch)).contains("SYN-1");
    }

    @Test
    void withoutAReportNoRuleIsNamed() {
        DuplicateKeyException bare = new DuplicateKeyException("refused");
        assertThat(DatabaseRefusals.constraint(bare)).isNull();
        assertThat(DatabaseRefusals.by(bare, "users_email_key")).isFalse();
        assertThat(DatabaseRefusals.detail(bare)).isNull();
    }
}
