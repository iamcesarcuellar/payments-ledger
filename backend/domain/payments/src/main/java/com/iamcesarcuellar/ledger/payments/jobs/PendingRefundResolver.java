package com.iamcesarcuellar.ledger.payments.jobs;

import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import com.iamcesarcuellar.ledger.payments.internal.IncomingPayment;
import com.iamcesarcuellar.ledger.payments.internal.PaymentRefund;
import com.iamcesarcuellar.ledger.payments.internal.PaymentRefundService;
import com.iamcesarcuellar.ledger.payments.internal.PaymentRefundService.PreparedRefund;
import com.iamcesarcuellar.ledger.payments.internal.PaymentRepository;
import com.iamcesarcuellar.ledger.payments.internal.PaymentsMetrics;
import com.iamcesarcuellar.ledger.payments.internal.PaymentsProperties;
import com.iamcesarcuellar.ledger.payments.internal.RefundRepository;
import com.iamcesarcuellar.ledger.payments.rail.InstantPaymentRail;
import com.iamcesarcuellar.ledger.payments.rail.RailAnswer;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Settles the refunds the rail left without an answer, as returns are settled (ADR 38, 65): it asks the rail how each
 * one ended and resolves it (the hold captured or released), or, when the rail never got the refund, sends the very
 * same message again. The money stays apart until then.
 */
class PendingRefundResolver {

    private static final Logger log = LoggerFactory.getLogger(PendingRefundResolver.class);

    private final RefundRepository refunds;
    private final PaymentRepository payments;
    private final PaymentRefundService service;
    private final InstantPaymentRail rail;
    private final PaymentsMetrics metrics;
    private final PaymentsProperties properties;
    private final ObservationRegistry observations;
    private final Clock clock;
    private final int batchSize;

    PendingRefundResolver(
            RefundRepository refunds,
            PaymentRepository payments,
            PaymentRefundService service,
            InstantPaymentRail rail,
            PaymentsMetrics metrics,
            PaymentsProperties properties,
            ObservationRegistry observations,
            Clock clock,
            @Value("${ledger.payments.jobs.batch-size:100}") int batchSize) {
        this.refunds = refunds;
        this.payments = payments;
        this.service = service;
        this.rail = rail;
        this.metrics = metrics;
        this.properties = properties;
        this.observations = observations;
        this.clock = clock;
        this.batchSize = batchSize;
    }

    @Scheduled(
            initialDelayString = "${ledger.payments.jobs.initial-delay:PT10S}",
            fixedDelayString = "${ledger.payments.jobs.interval:PT5S}")
    void resolvePending() {
        Observation.createNotStarted("ledger.payments.resolve.refunds", observations)
                .contextualName("resolve pending refunds")
                .observe(() -> {
                    for (PaymentRefund pending :
                            refunds.pending(clock.instant().minus(properties.returnWait()), batchSize)) {
                        IncomingPayment payment = payments.find(pending.organizationId(), pending.paymentId())
                                .orElseThrow();
                        PreparedRefund prepared = service.prepared(payment, pending);
                        RailAnswer answer = rail.returnStatus(prepared.participantId(), pending.railMessageId());
                        metrics.statusQueried("refund", answer.outcome().name().toLowerCase(Locale.ROOT));
                        if (answer.outcome() == RailAnswer.Outcome.NOT_FOUND) {
                            answer = service.send(prepared);
                        }
                        if (!answer.isFinal()) {
                            continue;
                        }
                        try {
                            service.resolve(pending.organizationId(), pending.id(), answer);
                        } catch (ApiProblem | IllegalStateException refused) {
                            log.warn(
                                    "The rail's answer about refund {} was not applied: {}",
                                    pending.id(),
                                    refused.getMessage());
                        }
                    }
                });
    }
}
