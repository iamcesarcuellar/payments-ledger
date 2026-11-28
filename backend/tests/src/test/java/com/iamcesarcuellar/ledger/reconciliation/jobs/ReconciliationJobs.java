package com.iamcesarcuellar.ledger.reconciliation.jobs;

import org.springframework.context.ApplicationContext;

/** The reconciliation's jobs, run by hand from the tests: they are built in the tests' application but never scheduled. */
public final class ReconciliationJobs {

    private ReconciliationJobs() {
    }

    public static void readMailboxes(ApplicationContext context) {
        context.getBean(ReconciliationJob.class).readMailboxes();
    }

    public static void reconcile(ApplicationContext context) {
        context.getBean(ReconciliationJob.class).reconcile();
    }
}
