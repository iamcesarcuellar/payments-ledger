package com.iamcesarcuellar.ledger.payouts.internal;

import com.iamcesarcuellar.ledger.payments.rail.simulator.RailSignatures;
import com.iamcesarcuellar.ledger.payouts.bank.PayoutBank;
import com.iamcesarcuellar.ledger.payouts.bank.simulator.BankProperties;
import com.iamcesarcuellar.ledger.payouts.bank.simulator.SimulatorBank;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/** The bank payouts are paid through: the bank of this repository's simulator is its only adapter (ADR 67). */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({PayoutsProperties.class, BankProperties.class})
public class PayoutsConfiguration {

    @Bean
    PayoutBank payoutBank(
            BankProperties properties,
            RailSignatures signatures,
            JsonMapper json,
            ObservationRegistry observations,
            Clock clock) {
        return new SimulatorBank(properties, signatures, json, observations, clock);
    }
}
