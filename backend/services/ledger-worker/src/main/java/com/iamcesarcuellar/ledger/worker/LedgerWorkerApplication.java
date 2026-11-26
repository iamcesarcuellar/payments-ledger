package com.iamcesarcuellar.ledger.worker;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Background work: it folds balance deltas, expires holds, purges expired idempotency keys and, later,
 * consumes events. It connects to PostgreSQL and Kafka and reports both in its health. It serves no API:
 * of the domain modules it scans only the {@code jobs} packages, and web security and JPA, which arrive
 * with the modules on the classpath, stay off.
 */
@SpringBootApplication(
        scanBasePackages = {
            "com.iamcesarcuellar.ledger.common",
            "com.iamcesarcuellar.ledger.worker",
            "com.iamcesarcuellar.ledger.ledger.jobs"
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
