package com.iamcesarcuellar.ledger.worker;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Event consumers. It connects to PostgreSQL and Kafka and reports both in its health. */
@SpringBootApplication(scanBasePackages = "com.iamcesarcuellar.ledger")
public class LedgerWorkerApplication {

    public static void main(String[] args) {
        SpringApplication.run(LedgerWorkerApplication.class, args);
    }
}
