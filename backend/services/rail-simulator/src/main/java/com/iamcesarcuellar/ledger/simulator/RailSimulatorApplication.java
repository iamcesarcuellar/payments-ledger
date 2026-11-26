package com.iamcesarcuellar.ledger.simulator;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * A simulated instant-payment rail and bank, part of this repository. It never connects to a real
 * rail, bank or institution.
 */
@SpringBootApplication(scanBasePackages = "com.iamcesarcuellar.ledger")
public class RailSimulatorApplication {

    public static void main(String[] args) {
        SpringApplication.run(RailSimulatorApplication.class, args);
    }
}
