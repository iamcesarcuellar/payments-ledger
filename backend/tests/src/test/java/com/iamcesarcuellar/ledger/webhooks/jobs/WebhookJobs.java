package com.iamcesarcuellar.ledger.webhooks.jobs;

import org.springframework.context.ApplicationContext;

/** The webhooks' sender, run by hand from the tests: it is built in the tests' application but never scheduled. */
public final class WebhookJobs {

    private WebhookJobs() {
    }

    public static void sendDue(ApplicationContext context) {
        context.getBean(DeliverySender.class).sendDue();
    }
}
