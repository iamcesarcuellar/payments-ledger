package com.iamcesarcuellar.ledger.ledger.jobs;

import org.springframework.context.ApplicationContext;

/** The ledger's jobs, run by hand from the tests: they are built in the tests' application but never scheduled. */
public final class LedgerJobs {

    private LedgerJobs() {
    }

    public static void foldBalances(ApplicationContext context) {
        context.getBean(BalanceFolder.class).foldPending();
    }

    public static void expireHolds(ApplicationContext context) {
        context.getBean(HoldExpirer.class).expireDue();
    }

    public static void seal(ApplicationContext context) {
        context.getBean(SealingJob.class).sealWaiting();
    }
}
