package com.iamcesarcuellar.ledger.reconciliation.internal;

import com.iamcesarcuellar.ledger.payments.rail.simulator.RailProperties;
import com.iamcesarcuellar.ledger.payments.rail.simulator.RailSignatures;
import com.iamcesarcuellar.ledger.reconciliation.rail.SettlementFiles;
import com.iamcesarcuellar.ledger.reconciliation.rail.simulator.SimulatorSettlementFiles;
import io.micrometer.observation.ObservationRegistry;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.json.JsonMapper;

/**
 * The rail reconciliation takes its settlement files from: the simulator of this repository is its only adapter (ADR 90),
 * reached at the rail's address with each participant's signature, as payments reaches it.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ReconciliationConfiguration.ReconciliationProperties.class)
public class ReconciliationConfiguration {

    /**
     * How reconciliation reads the rail and its own copy of the ledger ({@code ledger.reconciliation}).
     *
     * @param mailboxLimit    entries of the mailbox read per request
     * @param watermarkMargin how far behind now the copy of the ledger is checked complete before what arrived after a cut
     *                        is matched: entries being recorded at that moment commit within it
     * @param filesPerRun     files of one organization the worker reconciles in one run, at most
     */
    @ConfigurationProperties("ledger.reconciliation")
    public record ReconciliationProperties(Integer mailboxLimit, Duration watermarkMargin, Integer filesPerRun) {

        public ReconciliationProperties {
            mailboxLimit = mailboxLimit == null ? 50 : mailboxLimit;
            watermarkMargin = watermarkMargin == null ? Duration.ofSeconds(5) : watermarkMargin;
            filesPerRun = filesPerRun == null ? 5 : filesPerRun;
        }
    }

    @Bean
    SettlementFiles settlementFiles(
            RailProperties properties, RailSignatures signatures, JsonMapper json, ObservationRegistry observations) {
        return new SimulatorSettlementFiles(properties, signatures, json, observations);
    }
}
