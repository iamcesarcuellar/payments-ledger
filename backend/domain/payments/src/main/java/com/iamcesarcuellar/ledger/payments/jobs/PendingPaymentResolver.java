package com.iamcesarcuellar.ledger.payments.jobs;

import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import com.iamcesarcuellar.ledger.payments.internal.IncomingPayment;
import com.iamcesarcuellar.ledger.payments.internal.IncomingPaymentService;
import com.iamcesarcuellar.ledger.payments.internal.PaymentRepository;
import com.iamcesarcuellar.ledger.payments.internal.PaymentRepository.Awaiting;
import com.iamcesarcuellar.ledger.payments.internal.PaymentsMetrics;
import com.iamcesarcuellar.ledger.payments.internal.PaymentsProperties;
import com.iamcesarcuellar.ledger.payments.rail.InstantPaymentRail;
import com.iamcesarcuellar.ledger.payments.rail.RailAnswer;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Asks the rail about accepted payments whose confirmation did not arrive within a short wait, and applies the
 * answer as the notice would have: completed (or unapplied), failed, or still pending. The question goes out with
 * no transaction open; each answer is applied in a transaction of its own, the payment's row locked first, so a
 * notice arriving at the same moment and this job never apply the same answer twice (ADR 36).
 */
class PendingPaymentResolver {

    private static final Logger log = LoggerFactory.getLogger(PendingPaymentResolver.class);

    private final PaymentRepository payments;
    private final IncomingPaymentService incoming;
    private final InstantPaymentRail rail;
    private final PaymentsMetrics metrics;
    private final PaymentsProperties properties;
    private final ObservationRegistry observations;
    private final Clock clock;
    private final int batchSize;
    private final AtomicLong waiting = new AtomicLong();
    private final AtomicReference<Instant> oldest = new AtomicReference<>();

    PendingPaymentResolver(
            PaymentRepository payments,
            IncomingPaymentService incoming,
            InstantPaymentRail rail,
            PaymentsMetrics metrics,
            PaymentsProperties properties,
            ObservationRegistry observations,
            MeterRegistry meters,
            Clock clock,
            @Value("${ledger.payments.jobs.batch-size:100}") int batchSize) {
        this.payments = payments;
        this.incoming = incoming;
        this.rail = rail;
        this.metrics = metrics;
        this.properties = properties;
        this.observations = observations;
        this.clock = clock;
        this.batchSize = batchSize;
        Gauge.builder("ledger.payments.incoming.awaiting", waiting, AtomicLong::get)
                .description(
                        "Accepted incoming payments waiting for the rail's confirmation when the worker last looked")
                .register(meters);
        Gauge.builder("ledger.payments.incoming.awaiting.oldest.age", this, PendingPaymentResolver::oldestAgeSeconds)
                .description("How long the oldest accepted payment has waited for the rail's confirmation")
                .baseUnit("seconds")
                .register(meters);
    }

    @Scheduled(
            initialDelayString = "${ledger.payments.jobs.initial-delay:PT10S}",
            fixedDelayString = "${ledger.payments.jobs.interval:PT5S}")
    void resolveAwaiting() {
        Observation.createNotStarted("ledger.payments.resolve.awaiting", observations)
                .contextualName("resolve awaiting payments")
                .observe(() -> {
                    Awaiting summary = payments.awaitingSummary();
                    waiting.set(summary.count());
                    oldest.set(summary.oldest());
                    for (IncomingPayment payment :
                            payments.awaiting(clock.instant().minus(properties.confirmationWait()), batchSize)) {
                        RailAnswer answer = rail.transferStatus(
                                payment.participantId(), payment.railTransactionId(), payment.railMessageId());
                        metrics.statusQueried(
                                "transfer", answer.outcome().name().toLowerCase(Locale.ROOT));
                        if (answer.outcome() == RailAnswer.Outcome.NO_ANSWER
                                || answer.outcome() == RailAnswer.Outcome.PENDING) {
                            continue;
                        }
                        try {
                            incoming.applyAnswer(payment.organizationId(), payment.id(), answer);
                        } catch (ApiProblem | IllegalStateException refused) {
                            log.warn(
                                    "The rail's answer about payment {} was not applied: {}",
                                    payment.id(),
                                    refused.getMessage());
                        }
                    }
                });
    }

    private double oldestAgeSeconds() {
        Instant since = oldest.get();
        return since == null
                ? 0
                : Math.max(0, Duration.between(since, clock.instant()).toMillis() / 1000.0);
    }
}
