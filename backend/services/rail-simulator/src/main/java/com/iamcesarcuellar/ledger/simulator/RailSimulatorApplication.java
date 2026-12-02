package com.iamcesarcuellar.ledger.simulator;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * A simulated instant-payment rail, part of this repository and modelled on the public architecture of an
 * interoperable instant-payment system: a key directory and a mechanism that settles each transfer gross and at
 * once; and a simulated bank that pays the ledger's payouts in batches answered when its business day closes
 * (ADR 63, 67). It never connects to a real rail, bank, clearing house or institution, and every piece of its data
 * is synthetic (ADR 34). It shares no domain code and no table with the ledger: of the common module it takes only
 * the problem types, the guard on the text of requests and the telemetry, and the two talk over HTTP alone.
 */
@SpringBootApplication(
        scanBasePackages = {
            "com.iamcesarcuellar.ledger.simulator",
            "com.iamcesarcuellar.ledger.common.problem",
            "com.iamcesarcuellar.ledger.common.web",
            "com.iamcesarcuellar.ledger.common.text",
            "com.iamcesarcuellar.ledger.common.telemetry"
        })
@EnableConfigurationProperties(SimulatorProperties.class)
@EnableScheduling
public class RailSimulatorApplication {

    public static void main(String[] args) {
        SpringApplication.run(RailSimulatorApplication.class, args);
    }
}
