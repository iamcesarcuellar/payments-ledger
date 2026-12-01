package com.iamcesarcuellar.ledger.testing;

import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyKeyPurge;
import com.iamcesarcuellar.ledger.ledger.jobs.LedgerJobs;
import com.iamcesarcuellar.ledger.payments.jobs.PaymentJobs;
import com.iamcesarcuellar.ledger.payouts.jobs.PayoutJobs;
import com.iamcesarcuellar.ledger.reconciliation.jobs.ReconciliationJobs;
import com.iamcesarcuellar.ledger.webhooks.jobs.WebhookJobs;

/** The worker's jobs, each run once when a test asks: in the tests nothing runs on its own (ADR 130). */
public final class Jobs {

    private Jobs() {}

    public static void foldBalances() {
        LedgerJobs.foldBalances(TestApplication.context());
    }

    public static void expireHolds() {
        LedgerJobs.expireHolds(TestApplication.context());
    }

    public static void seal() {
        LedgerJobs.seal(TestApplication.context());
    }

    public static void resolveAwaitingPayments() {
        PaymentJobs.resolveAwaitingPayments(TestApplication.context());
    }

    public static void resolvePendingReturns() {
        PaymentJobs.resolvePendingReturns(TestApplication.context());
    }

    public static void resolvePendingRefunds() {
        PaymentJobs.resolvePendingRefunds(TestApplication.context());
    }

    public static void settleUnfinishedKeys() {
        PaymentJobs.settleUnfinishedKeys(TestApplication.context());
    }

    public static void cutPayoutBatches() {
        PayoutJobs.cutoff(TestApplication.context());
    }

    public static void exchangeWithTheBank() {
        PayoutJobs.exchangeWithTheBank(TestApplication.context());
    }

    public static void readMailboxes() {
        ReconciliationJobs.readMailboxes(TestApplication.context());
    }

    public static void reconcile() {
        ReconciliationJobs.reconcile(TestApplication.context());
    }

    public static void sendWebhooks() {
        WebhookJobs.sendDue(TestApplication.context());
    }

    public static void purgeSessions() {
        TestApplication.bean(com.iamcesarcuellar.ledger.identity.jobs.SessionPurge.class)
                .purge();
    }

    public static void purgeIdempotencyKeys() {
        TestApplication.bean(IdempotencyKeyPurge.class).purge();
    }
}
