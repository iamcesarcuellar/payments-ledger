package com.iamcesarcuellar.ledger.payouts.jobs;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/**
 * The background jobs of payouts: the cutoff that closes the batches at the scheduled time, and the exchange of files
 * with the bank (sending batches, taking its files, applying them, asking about the batches it has not answered). Only
 * the worker switches them on ({@code ledger.payouts.jobs.enabled}); the API never talks to the bank on its own.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "ledger.payouts.jobs.enabled", havingValue = "true")
@Import({BatchCutoffJob.class, BankExchangeJob.class})
public class PayoutJobsConfiguration {
}
