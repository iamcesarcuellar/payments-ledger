package com.iamcesarcuellar.ledger.payouts.jobs;

import com.iamcesarcuellar.ledger.common.ids.Actors;
import com.iamcesarcuellar.ledger.payouts.Cutoff;
import com.iamcesarcuellar.ledger.payouts.internal.Batch;
import com.iamcesarcuellar.ledger.payouts.internal.BatchService;
import com.iamcesarcuellar.ledger.payouts.internal.PayoutRepository;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Closes the batches at the cutoff (ADR 61): by default from Monday to Friday at 15:00, Colombia's time, every
 * organization with requested payouts gets its batches, cut by the system actor. A cut that fails for one organization
 * (the simulator down when it must be enrolled, for instance) leaves its payouts requested for the next cutoff or for a
 * member's "close now".
 */
class BatchCutoffJob {

    private static final Logger log = LoggerFactory.getLogger(BatchCutoffJob.class);

    private final PayoutRepository payouts;
    private final BatchService batches;

    BatchCutoffJob(PayoutRepository payouts, BatchService batches) {
        this.payouts = payouts;
        this.batches = batches;
    }

    @Scheduled(
            cron = "${ledger.payouts.cutoff:0 0 15 * * MON-FRI}",
            zone = "${ledger.payouts.cutoff-zone:America/Bogota}")
    void cutoff() {
        for (UUID organizationId : payouts.organizationsWithRequested()) {
            try {
                List<Batch> made = batches.cut(organizationId, Cutoff.SCHEDULED, Actors.SYSTEM);
                log.info("Cutoff: {} batches for organization {}", made.size(), organizationId);
            } catch (RuntimeException failed) {
                log.warn(
                        "Cutoff: the payouts of organization {} wait for the next cut: {}",
                        organizationId,
                        failed.getMessage());
            }
        }
    }
}
