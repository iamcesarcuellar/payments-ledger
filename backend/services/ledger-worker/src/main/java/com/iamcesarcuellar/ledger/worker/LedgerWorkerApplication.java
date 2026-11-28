package com.iamcesarcuellar.ledger.worker;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Background work: it folds balance deltas, expires holds, purges expired idempotency keys and published events,
 * settles with the rail the payments, returns, refunds and keys its answers left open, cuts the payout batches at the
 * cutoff and exchanges their files with the bank, consumes the events (the movements projection, webhooks and the
 * ledger's side of reconciliation), sends the webhook deliveries, and reads the rail's settlement files and reconciles
 * them. It connects to PostgreSQL and Kafka and reports both in its health. It serves no API (ADR 45): of the domain
 * modules it scans the {@code jobs} packages, the {@code internal} packages of the modules whose entry points those jobs
 * use (accounts, ledger, pricing, payments, payouts, reconciliation, webhooks) and the ledger's {@code projection}
 * package, never a {@code web} package; its management endpoint carries the operations of the events (ADR 83). Web
 * security and JPA, which arrive with the modules on the classpath, stay off, so nothing it assembles may need
 * identity's JPA.
 */
@SpringBootApplication(
        scanBasePackages = {
            "com.iamcesarcuellar.ledger.common",
            "com.iamcesarcuellar.ledger.worker",
            "com.iamcesarcuellar.ledger.identity.jobs",
            "com.iamcesarcuellar.ledger.ledger.jobs",
            "com.iamcesarcuellar.ledger.ledger.projection",
            "com.iamcesarcuellar.ledger.accounts.internal",
            "com.iamcesarcuellar.ledger.ledger.internal",
            "com.iamcesarcuellar.ledger.pricing.internal",
            "com.iamcesarcuellar.ledger.payments.internal",
            "com.iamcesarcuellar.ledger.payments.jobs",
            "com.iamcesarcuellar.ledger.payouts.internal",
            "com.iamcesarcuellar.ledger.payouts.jobs",
            "com.iamcesarcuellar.ledger.reconciliation.internal",
            "com.iamcesarcuellar.ledger.reconciliation.jobs",
            "com.iamcesarcuellar.ledger.webhooks.internal",
            "com.iamcesarcuellar.ledger.webhooks.jobs"
        },
        excludeName = {
            "org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration",
            "org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration",
            "org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration",
            "org.springframework.boot.security.autoconfigure.web.servlet.SecurityFilterAutoConfiguration",
            "org.springframework.boot.security.autoconfigure.actuate.web.servlet.ManagementWebSecurityAutoConfiguration",
            "org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration",
            "org.springframework.boot.hibernate.autoconfigure.metrics.HibernateMetricsAutoConfiguration",
            "org.springframework.boot.data.jpa.autoconfigure.DataJpaRepositoriesAutoConfiguration"
        })
@EnableScheduling
public class LedgerWorkerApplication {

    public static void main(String[] args) {
        SpringApplication.run(LedgerWorkerApplication.class, args);
    }
}
