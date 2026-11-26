package com.iamcesarcuellar.ledger.api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/** The write and read core of the ledger, served as the HTTP API. */
@SpringBootApplication(scanBasePackages = "com.iamcesarcuellar.ledger")
@EntityScan("com.iamcesarcuellar.ledger")
@EnableJpaRepositories("com.iamcesarcuellar.ledger")
public class LedgerApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(LedgerApiApplication.class, args);
    }
}
