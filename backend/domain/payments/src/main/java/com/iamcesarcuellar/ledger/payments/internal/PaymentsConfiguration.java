package com.iamcesarcuellar.ledger.payments.internal;

import com.iamcesarcuellar.ledger.payments.rail.InstantPaymentRail;
import com.iamcesarcuellar.ledger.payments.rail.simulator.RailProperties;
import com.iamcesarcuellar.ledger.payments.rail.simulator.RailSignatures;
import com.iamcesarcuellar.ledger.payments.rail.simulator.SimulatorRail;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/** The rail the payments module talks to: the simulator of this repository is its only adapter (ADR 34). */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({PaymentsProperties.class, RailProperties.class})
public class PaymentsConfiguration {

    @Bean
    RailSignatures railSignatures(RailProperties properties, Clock clock) {
        return new RailSignatures(properties.signingSecret(), properties.signatureWindow(), clock);
    }

    @Bean
    InstantPaymentRail instantPaymentRail(
            RailProperties properties,
            RailSignatures signatures,
            JsonMapper json,
            ObservationRegistry observations,
            Clock clock) {
        return new SimulatorRail(properties, signatures, json, observations, clock);
    }
}
