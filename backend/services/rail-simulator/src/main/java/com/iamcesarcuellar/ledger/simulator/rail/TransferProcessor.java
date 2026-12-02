package com.iamcesarcuellar.ledger.simulator.rail;

import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.simulator.messages.Messages;
import com.iamcesarcuellar.ledger.simulator.settlement.SettlementRepository;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Carries a pending transfer to its end, on a virtual thread of its own (ADR 35): delivers the order (pacs.008)
 * to the creditor participant and waits for its answer; if it accepts, settles the transfer gross and at once,
 * moving both positions in one transaction, and confirms the settlement to the creditor (pacs.002 ACSC). The
 * whole transfer has a deadline: an answer after it never settles anything (the database's clock decides), and
 * the transfer is rejected for time, AB05 when the creditor's answer did not come in time, AB06 when the rail
 * itself did not finish (the order went out late, or the deadline passed while settling). A creditor that may
 * have accepted is told of every rejection (pacs.002 RJCT). The faults taken when the order arrived act here.
 */
@Component
public class TransferProcessor {

    private static final Logger log = LoggerFactory.getLogger(TransferProcessor.class);
    private static final Set<String> REASONS = Set.of("AC03", "AC04", "AM02", "AM03", "AM05", "AB05", "AB06", "MS03");

    private final ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor();
    private final TransferRepository transfers;
    private final ParticipantRepository participants;
    private final PositionRepository positions;
    private final ParticipantClient client;
    private final SettlementRepository settlementDay;
    private final SimulatorMetrics metrics;
    private final ObservationRegistry observations;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public TransferProcessor(
            TransferRepository transfers,
            ParticipantRepository participants,
            PositionRepository positions,
            ParticipantClient client,
            SettlementRepository settlementDay,
            SimulatorMetrics metrics,
            ObservationRegistry observations,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.transfers = transfers;
        this.participants = participants;
        this.positions = positions;
        this.client = client;
        this.settlementDay = settlementDay;
        this.metrics = metrics;
        this.observations = observations;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /** Processes the transfer in the background, in the trace of the request that started it. */
    public void start(UUID transferId, AppliedFaults faults) {
        Observation parent = observations.getCurrentObservation();
        // Executed, not submitted: what the processing fails with reaches the thread's handler instead of a future no
        // one reads.
        threads.execute(() -> Observation.createNotStarted("rail.transfer.process", observations)
                .contextualName("process transfer")
                .parentObservation(parent)
                .observe(() -> {
                    try {
                        process(transferId, faults);
                    } catch (RuntimeException failure) {
                        log.error(
                                "Transfer {} could not be processed; the deadline sweeper ends it",
                                transferId,
                                failure);
                    }
                }));
    }

    private void process(UUID id, AppliedFaults faults) {
        Transfer transfer = transfers.find(id).orElseThrow();
        Participant creditor = participants.find(transfer.creditorParticipant()).orElseThrow();
        faults.kinds().forEach(kind -> metrics.faultApplied(kind, "transfer"));
        if (faults.has(Fault.SLOW_DELIVERY)) {
            sleep(Duration.ofSeconds(faults.seconds(Fault.SLOW_DELIVERY)));
        }
        boolean deliveredLate = transfers.millisToDeadline(id) <= 0;
        transfers.delivered(id);
        Messages.Status answer = deliver(creditor, transfer, faults.copies());
        if (faults.has(Fault.DROP_RESPONSE)) {
            answer = null;
        }
        boolean answeredInTime = answer != null && transfers.millisToDeadline(id) > 0;
        if (answer != null) {
            transfers.answered(id, "ACCP".equals(answer.status()) ? "ACCP" : "RJCT");
        }
        if (answer != null && "RJCT".equals(answer.status()) && answeredInTime) {
            String reason = REASONS.contains(answer.reason()) ? answer.reason() : "MS03";
            if (transfers.reject(id, reason)) {
                resolved(id, "rejected", reason);
            }
            return;
        }
        if (answer != null && "ACCP".equals(answer.status()) && answeredInTime) {
            if (faults.has(Fault.REJECT)) {
                if (transfers.reject(id, "MS03")) {
                    resolved(id, "rejected", "MS03");
                }
            } else if (settle(transfer)) {
                resolved(id, "settled", null);
            } else {
                // The deadline passed between the answer and the settlement: the rail did not finish in time.
                waitForDeadline(id);
                if (transfers.reject(id, "AB06")) {
                    resolved(id, "rejected", "AB06");
                }
            }
        } else {
            waitForDeadline(id);
            String reason = deliveredLate ? "AB06" : "AB05";
            if (transfers.reject(id, reason)) {
                resolved(id, "rejected", reason);
            }
        }
        tell(creditor, transfers.find(id).orElseThrow(), faults);
    }

    /** Tells the creditor how the transfer ended: settled, or rejected after it may have accepted it. */
    private void tell(Participant creditor, Transfer transfer, AppliedFaults faults) {
        // A creditor that refused the transfer itself knows how it ended; one that accepted it, or whose answer was
        // lost or came late, is told.
        if (transfer.isPending()
                || ("rejected".equals(transfer.status()) && "RJCT".equals(transfer.creditorAnswer()))) {
            return;
        }
        boolean settled = "settled".equals(transfer.status());
        if (faults.has(Fault.SLOW_CONFIRMATION)) {
            sleep(Duration.ofSeconds(faults.seconds(Fault.SLOW_CONFIRMATION)));
        }
        if (settled && faults.has(Fault.DROP_CONFIRMATION)) {
            log.info("Transfer {} settled; its confirmation is dropped by a fault", transfer.id());
            return;
        }
        byte[] notice = Messages.status(
                messageId(),
                clock.instant(),
                transfer.deliveryMessageId(),
                Messages.PACS_008,
                transfer.endToEndId(),
                transfer.id().toString(),
                settled ? "ACSC" : "RJCT",
                settled ? null : transfer.reason(),
                settled ? transfer.resolvedAt() : null);
        boolean delivered = false;
        for (ParticipantClient.Answer answer : all(creditor, "/status-reports", notice, faults.copies())) {
            delivered |= answer != null && answer.status() / 100 == 2;
        }
        if (delivered) {
            transfers.notified(transfer.id());
        }
    }

    /** Delivers the order, in as many copies as a duplicate fault asks for, and reads the first answer that came. */
    private Messages.Status deliver(Participant creditor, Transfer transfer, int copies) {
        byte[] order = Messages.transfer(
                new Messages.Delivery(
                        transfer.deliveryMessageId(),
                        transfer.id().toString(),
                        transfer.endToEndId(),
                        transfer.amount(),
                        transfer.currency(),
                        transfer.acceptedAt(),
                        transfer.debtorName(),
                        transfer.debtorAccount(),
                        transfer.debtorParticipant(),
                        transfer.creditorParticipant(),
                        transfer.creditorName(),
                        transfer.creditorAccount(),
                        transfer.keyType(),
                        transfer.keyValue(),
                        transfer.reference()),
                clock.instant());
        for (ParticipantClient.Answer answer : all(creditor, "/transfers", order, copies)) {
            if (answer != null && answer.status() == 200) {
                Messages.Status status = Messages.readStatus(answer.body());
                if (status != null && transfer.id().toString().equals(status.transactionId())) {
                    return status;
                }
            }
        }
        return null;
    }

    /**
     * Settles in one transaction: the transfer, only before its deadline, both positions, and its settlement with the
     * settlement date in force, read under the shared lock a close waits for (ADR 88).
     */
    private boolean settle(Transfer transfer) {
        Boolean settled = transactions.execute(status -> {
            if (!transfers.settle(transfer.id())) {
                return false;
            }
            positions.move(
                    transfer.debtorParticipant(),
                    transfer.creditorParticipant(),
                    transfer.currency(),
                    transfer.amount());
            settlementDay.recordTransfer(transfer.id(), settlementDay.dateForSettling());
            return true;
        });
        return Boolean.TRUE.equals(settled);
    }

    /** The message sent {@code copies} times at once; a single copy goes on this thread. */
    private List<ParticipantClient.Answer> all(Participant participant, String path, byte[] message, int copies) {
        if (copies <= 1) {
            List<ParticipantClient.Answer> one = new ArrayList<>();
            one.add(client.post(participant, path, message));
            return one;
        }
        List<Future<ParticipantClient.Answer>> sent = new ArrayList<>();
        for (int copy = 0; copy < copies; copy++) {
            sent.add(threads.submit(() -> client.post(participant, path, message)));
        }
        List<ParticipantClient.Answer> answers = new ArrayList<>();
        for (Future<ParticipantClient.Answer> future : sent) {
            try {
                answers.add(future.get());
            } catch (Exception lost) {
                answers.add(null);
            }
        }
        return answers;
    }

    private void waitForDeadline(UUID id) {
        long millis = transfers.millisToDeadline(id);
        if (millis >= 0) {
            sleep(Duration.ofMillis(millis + 50));
        }
    }

    private void resolved(UUID id, String outcome, String reason) {
        Transfer transfer = transfers.find(id).orElseThrow();
        metrics.transferResolved(
                outcome,
                reason,
                transfer.resolvedAt() == null ? null : Duration.between(transfer.acceptedAt(), transfer.resolvedAt()));
    }

    private static void sleep(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    static String messageId() {
        return Ids.newId().toString().replace("-", "");
    }
}
