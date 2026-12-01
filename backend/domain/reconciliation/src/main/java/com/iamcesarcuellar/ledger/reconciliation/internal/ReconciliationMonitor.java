package com.iamcesarcuellar.ledger.reconciliation.internal;

import com.iamcesarcuellar.ledger.reconciliation.internal.ProofService.Proof;
import com.iamcesarcuellar.ledger.reconciliation.internal.ReconciliationParticipantRepository.Participant;
import java.time.Instant;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * What the worker measures of reconciliation every few seconds (ADR 96): the files that wait, the oldest open difference,
 * and every organization's proof of balance, each read in its own snapshot. What a proof leaves unexplained is logged as
 * an error and kept in a gauge that must stay at zero.
 */
@Component
public class ReconciliationMonitor {

    private static final Logger log = LoggerFactory.getLogger(ReconciliationMonitor.class);

    private final ReconciliationParticipantRepository participants;
    private final SettlementFileRepository files;
    private final DifferenceRepository differences;
    private final ReconciliationQueries queries;
    private final ReconciliationMetrics metrics;
    private final TransactionTemplate transactions;

    public ReconciliationMonitor(
            ReconciliationParticipantRepository participants,
            SettlementFileRepository files,
            DifferenceRepository differences,
            ReconciliationQueries queries,
            ReconciliationMetrics metrics,
            PlatformTransactionManager transactionManager) {
        this.participants = participants;
        this.files = files;
        this.differences = differences;
        this.queries = queries;
        this.metrics = metrics;
        this.transactions = new TransactionTemplate(transactionManager);
        this.transactions.setReadOnly(true);
    }

    public void measure() {
        long waiting = transactions.execute(status -> files.waitingCount());
        Optional<Instant> oldest = transactions.execute(status -> differences.oldestOpen());
        long unexplained = 0;
        long organizations = 0;
        for (Participant participant : transactions.execute(status -> participants.all())) {
            Proof proof = queries.proofOf(participant);
            if (proof.unexplained() != 0) {
                unexplained += Math.abs(proof.unexplained());
                organizations++;
                log.error(
                        "The proof of balance of organization {} leaves {} unexplained: a defect",
                        participant.organizationId(),
                        proof.unexplained());
            }
        }
        metrics.measured(waiting, oldest == null ? null : oldest.orElse(null), unexplained, organizations);
    }
}
