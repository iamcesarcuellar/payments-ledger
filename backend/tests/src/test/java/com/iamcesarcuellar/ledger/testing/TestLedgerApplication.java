package com.iamcesarcuellar.ledger.testing;

import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/**
 * The tests' application (ADR 130): what the API assembles (every module, its web layer, its security and its
 * migrations) plus the worker's jobs, built as beans but never scheduled, so that a test runs each job when it wants it.
 * The services' own application classes, the worker's Kafka consumers and the simulator stay out: the relay and the
 * consumers are replaced by the tests' publisher ({@link TestEvents}), and the rail, the bank and the mailbox of
 * settlement files by doubles at the ledger's own ports ({@link TestBeans}).
 */
@SpringBootConfiguration
@EnableAutoConfiguration
@ComponentScan(
        basePackages = "com.iamcesarcuellar.ledger",
        excludeFilters =
                @ComponentScan.Filter(
                        type = FilterType.REGEX,
                        pattern = {
                            "com\\.iamcesarcuellar\\.ledger\\.worker\\..*",
                            "com\\.iamcesarcuellar\\.ledger\\.simulator\\..*",
                            "com\\.iamcesarcuellar\\.ledger\\.testing\\..*",
                            "com\\.iamcesarcuellar\\.ledger\\.api\\.LedgerApiApplication"
                        }))
@EntityScan("com.iamcesarcuellar.ledger")
@EnableJpaRepositories("com.iamcesarcuellar.ledger")
@Import(TestBeans.class)
public class TestLedgerApplication {}
