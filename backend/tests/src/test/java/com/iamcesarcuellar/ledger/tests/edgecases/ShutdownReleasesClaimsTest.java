package com.iamcesarcuellar.ledger.tests.edgecases;

import static org.assertj.core.api.Assertions.assertThat;

import com.iamcesarcuellar.ledger.common.invariants.InvariantEvaluator;
import com.iamcesarcuellar.ledger.testing.Await;
import com.iamcesarcuellar.ledger.testing.TestApplication;
import com.iamcesarcuellar.ledger.testing.TestDatabase;
import com.iamcesarcuellar.ledger.testing.TestOrg;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * An instance that stops in the middle of an evaluation of the invariants, as the version a change of version replaces
 * does, releases the organization's claim before its connections close (ADR 229): without it, the claim stays until
 * its lease runs out, five minutes in which no other instance evaluates the organization. The evaluation is held in the
 * middle by a lock on the lines of the entries, which it reads; the application's own job of the invariants may be the
 * one that claimed the organization first, and is released the same.
 */
@Tag("edge-cases")
class ShutdownReleasesClaimsTest {

    @Test
    void anEvaluationStillRunningAtShutdownLeavesTheOrganizationUnclaimed() throws Exception {
        TestOrg organization = TestOrg.create();
        TestOrg.Wallet wallet = organization.wallet("customer");
        organization.fund(wallet, 10_000);
        InvariantEvaluator evaluator = TestApplication.context().getBean(InvariantEvaluator.class);
        Future<InvariantEvaluator.Attempt> evaluation;
        try (ExecutorService thread = Executors.newSingleThreadExecutor();
                Connection blocker = TestDatabase.connect()) {
            blocker.setAutoCommit(false);
            try (Statement lock = blocker.createStatement()) {
                lock.execute("LOCK TABLE ledger.entry_lines IN ACCESS EXCLUSIVE MODE");
            }
            evaluation = thread.submit(() -> evaluator.evaluate(organization.id, InvariantEvaluator.Trigger.COMMAND));
            Await.until(
                    "the organization claimed and its evaluation held by the lock",
                    Duration.ofSeconds(60),
                    () -> claimed(organization.id) && waiting(blocker));
            evaluator.releaseRunning(Duration.ofMillis(300));
            assertThat(claimed(organization.id))
                    .as("the organization's claim, released while its evaluation still waits for the lock")
                    .isFalse();
            assertThat(waiting(blocker))
                    .as("the evaluation, still running when its claim was released")
                    .isTrue();
            blocker.rollback();
        }
        assertThat(evaluation.get(2, TimeUnit.MINUTES))
                .as("the attempt, ended once the lock is gone")
                .isInstanceOfAny(InvariantEvaluator.Done.class, InvariantEvaluator.Busy.class);
        Await.until(
                "the organization unclaimed once every evaluation ended",
                Duration.ofSeconds(60),
                () -> !claimed(organization.id));
    }

    private static boolean claimed(UUID organizationId) {
        try (Connection connection = TestDatabase.connect();
                PreparedStatement query = connection.prepareStatement(
                        "SELECT running_since IS NOT NULL FROM common.invariant_evaluations WHERE organization_id = ?")) {
            query.setObject(1, organizationId);
            try (ResultSet row = query.executeQuery()) {
                return row.next() && row.getBoolean(1);
            }
        } catch (SQLException failed) {
            throw new IllegalStateException(
                    "The claim of organization " + organizationId + " could not be read", failed);
        }
    }

    /** Whether a statement waits for the lock this test holds: an evaluation in its middle. */
    private static boolean waiting(Connection blocker) {
        try (Statement query = blocker.createStatement();
                ResultSet row = query.executeQuery(
                        "SELECT count(*) FROM pg_locks WHERE NOT granted AND relation = 'ledger.entry_lines'::regclass")) {
            row.next();
            return row.getLong(1) > 0;
        } catch (SQLException failed) {
            throw new IllegalStateException("The locks could not be read", failed);
        }
    }
}
