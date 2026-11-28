package com.iamcesarcuellar.ledger.payouts.jobs;

import org.springframework.context.ApplicationContext;

/** The payouts' jobs, run by hand from the tests: they are built in the tests' application but never scheduled. */
public final class PayoutJobs {

    private PayoutJobs() {
    }

    public static void cutoff(ApplicationContext context) {
        context.getBean(BatchCutoffJob.class).cutoff();
    }

    public static void exchangeWithTheBank(ApplicationContext context) {
        context.getBean(BankExchangeJob.class).exchange();
    }
}
