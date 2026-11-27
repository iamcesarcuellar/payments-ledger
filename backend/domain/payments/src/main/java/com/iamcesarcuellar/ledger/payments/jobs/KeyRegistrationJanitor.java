package com.iamcesarcuellar.ledger.payments.jobs;

import com.iamcesarcuellar.ledger.payments.KeyStatus;
import com.iamcesarcuellar.ledger.payments.internal.KeyRepository;
import com.iamcesarcuellar.ledger.payments.internal.ParticipantService;
import com.iamcesarcuellar.ledger.payments.internal.PaymentsProperties;
import com.iamcesarcuellar.ledger.payments.internal.WalletKey;
import com.iamcesarcuellar.ledger.payments.internal.WalletKeyService;
import com.iamcesarcuellar.ledger.payments.rail.InstantPaymentRail;
import com.iamcesarcuellar.ledger.payments.rail.InstantPaymentRail.KeyRegistration;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Finishes key registrations and cancellations that a crash or a silent rail left half-done (ADR 40): a key
 * pending for longer than any registration takes is taken out of the rail's directory and refused; a key
 * cancelling is taken out of it and cancelled. Either way it ends in neither place, as its owner last asked.
 */
class KeyRegistrationJanitor {

    private final KeyRepository keys;
    private final WalletKeyService service;
    private final ParticipantService participants;
    private final InstantPaymentRail rail;
    private final PaymentsProperties properties;
    private final ObservationRegistry observations;
    private final Clock clock;
    private final int batchSize;

    KeyRegistrationJanitor(KeyRepository keys, WalletKeyService service, ParticipantService participants,
            InstantPaymentRail rail, PaymentsProperties properties, ObservationRegistry observations, Clock clock,
            @Value("${ledger.payments.jobs.batch-size:100}") int batchSize) {
        this.keys = keys;
        this.service = service;
        this.participants = participants;
        this.rail = rail;
        this.properties = properties;
        this.observations = observations;
        this.clock = clock;
        this.batchSize = batchSize;
    }

    @Scheduled(initialDelayString = "${ledger.payments.jobs.initial-delay:PT10S}",
            fixedDelayString = "${ledger.payments.jobs.key-interval:PT30S}")
    void settleUnfinished() {
        Observation.createNotStarted("ledger.payments.keys.settle", observations)
                .contextualName("settle unfinished keys")
                .observe(() -> {
                    for (WalletKey key : keys.unsettled(clock.instant().minus(properties.keyWait()), batchSize)) {
                        String participantId = participants.participantOf(key.organizationId()).orElse(null);
                        if (participantId == null
                                || rail.cancelKey(participantId, key.type(), key.value()).result() != KeyRegistration.Result.DONE) {
                            continue;
                        }
                        if (key.status() == KeyStatus.PENDING) {
                            service.refuseUnanswered(key);
                        } else {
                            service.finishCancelling(key);
                        }
                    }
                });
    }
}
