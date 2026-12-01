package com.iamcesarcuellar.ledger.payments.jobs;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/**
 * The background jobs of payments: they settle with the rail what its answers left open (payments, returns, refunds
 * and keys). Only the worker switches them on ({@code ledger.payments.jobs.enabled}); the API never asks the rail on
 * its own.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "ledger.payments.jobs.enabled", havingValue = "true")
@Import({
    PendingPaymentResolver.class,
    PendingReturnResolver.class,
    PendingRefundResolver.class,
    KeyRegistrationJanitor.class
})
public class PaymentJobsConfiguration {}
