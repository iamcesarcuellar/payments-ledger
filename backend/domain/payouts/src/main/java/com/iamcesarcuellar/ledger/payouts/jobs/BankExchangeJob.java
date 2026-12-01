package com.iamcesarcuellar.ledger.payouts.jobs;

import com.iamcesarcuellar.ledger.payouts.internal.BankExchange;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Exchanges files with the bank every few seconds (ADR 62): sends the batches cut, takes the files the bank published,
 * applies them once, and asks about the batches the bank has not answered; then measures what waits. Each step goes on
 * even when another fails, and the next run takes up whatever was left.
 */
class BankExchangeJob {

    private static final Logger log = LoggerFactory.getLogger(BankExchangeJob.class);

    private final BankExchange exchange;
    private final ObservationRegistry observations;
    private final int batchSize;

    BankExchangeJob(
            BankExchange exchange,
            ObservationRegistry observations,
            @Value("${ledger.payouts.jobs.batch-size:50}") int batchSize) {
        this.exchange = exchange;
        this.observations = observations;
        this.batchSize = batchSize;
    }

    @Scheduled(
            initialDelayString = "${ledger.payouts.jobs.initial-delay:PT10S}",
            fixedDelayString = "${ledger.payouts.jobs.interval:PT5S}")
    void exchange() {
        Observation.createNotStarted("ledger.payouts.bank.exchange", observations)
                .contextualName("exchange files with the bank")
                .observe(() -> {
                    step("send", () -> exchange.send(batchSize));
                    step("take", () -> exchange.take(batchSize));
                    step("apply", () -> exchange.apply(batchSize));
                    step("ask", () -> exchange.ask(batchSize));
                    step("measure", exchange::measure);
                });
    }

    private static void step(String name, Runnable work) {
        try {
            work.run();
        } catch (RuntimeException failed) {
            log.warn("The bank exchange could not {} this time: {}", name, failed.getMessage());
        }
    }
}
