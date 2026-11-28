package com.iamcesarcuellar.ledger.payments.jobs;

import org.springframework.context.ApplicationContext;

/** The payments' jobs, run by hand from the tests: they are built in the tests' application but never scheduled. */
public final class PaymentJobs {

    private PaymentJobs() {
    }

    public static void resolveAwaitingPayments(ApplicationContext context) {
        context.getBean(PendingPaymentResolver.class).resolveAwaiting();
    }

    public static void resolvePendingReturns(ApplicationContext context) {
        context.getBean(PendingReturnResolver.class).resolvePending();
    }

    public static void resolvePendingRefunds(ApplicationContext context) {
        context.getBean(PendingRefundResolver.class).resolvePending();
    }

    public static void settleUnfinishedKeys(ApplicationContext context) {
        context.getBean(KeyRegistrationJanitor.class).settleUnfinished();
    }
}
