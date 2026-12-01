package com.iamcesarcuellar.ledger.simulator.rail;

import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.simulator.messages.Messages;
import com.iamcesarcuellar.ledger.simulator.settlement.SettlementRepository;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * What a ledger participant asks of the rail, each request already verified as signed by it: registering and
 * cancelling its keys, returning transfers it received, and asking how its operations ended. A participant only
 * ever sees and touches what is its own.
 */
@Service
public class ParticipantDesk {

    private static final Set<String> KEY_TYPES = Set.of("document", "mobile", "email", "alphanumeric", "merchant_code");

    /** How a key registration ended: {@code created} the first time, the same registration again, or taken. */
    public enum Registration {
        CREATED,
        SAME,
        TAKEN
    }

    /** How the rail answered a status query or a return; empty {@code status} when it has no such operation. */
    public record Answer(
            String status,
            String reason,
            java.time.Instant settledAt,
            String originalMessageId,
            String originalMessageName,
            String endToEndId,
            String transactionId) {}

    private final DirectoryRepository directory;
    private final TransferRepository transfers;
    private final ReturnRepository returns;
    private final PositionRepository positions;
    private final SettlementRepository settlementDay;
    private final SimulatorMetrics metrics;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public ParticipantDesk(
            DirectoryRepository directory,
            TransferRepository transfers,
            ReturnRepository returns,
            PositionRepository positions,
            SettlementRepository settlementDay,
            SimulatorMetrics metrics,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.directory = directory;
        this.transfers = transfers;
        this.returns = returns;
        this.positions = positions;
        this.settlementDay = settlementDay;
        this.metrics = metrics;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    public boolean knownKeyType(String type) {
        return KEY_TYPES.contains(type);
    }

    public Registration register(
            Participant participant,
            String type,
            String value,
            String accountReference,
            String holderName,
            boolean merchant) {
        if (directory.register(
                type, value, participant.id(), accountReference, holderName, merchant, clock.instant())) {
            metrics.directoryChanged("register", "created");
            return Registration.CREATED;
        }
        Optional<DirectoryKey> active = directory.active(type, value);
        if (active.isPresent()
                && active.get().participantId().equals(participant.id())
                && active.get().accountReference().equals(accountReference)) {
            return Registration.SAME;
        }
        metrics.directoryChanged("register", "taken");
        return Registration.TAKEN;
    }

    /** True when the participant's key was in the directory and is gone now. */
    public boolean cancel(Participant participant, String type, String value) {
        boolean cancelled = directory.cancel(type, value, participant.id(), clock.instant());
        metrics.directoryChanged("cancel", cancelled ? "cancelled" : "absent");
        return cancelled;
    }

    /**
     * Decides a return at once, in one transaction with its transfer locked: settled (positions moved back) or
     * rejected. A transfer may be returned in parts, by several returns, while what they add up to stays within what
     * it settled; one that would go beyond is AM02 (ADR 69). The same message again answers the same decision; its
     * identifier with other content is AM05.
     */
    public RailReturn returnTransfer(Participant participant, Messages.Return message, AppliedFaults faults) {
        byte[] fingerprint = fingerprint(message);
        Optional<RailReturn> existing = returns.byMessage(participant.id(), message.messageId());
        if (existing.isPresent()) {
            return MessageDigest.isEqual(existing.get().fingerprint(), fingerprint)
                    ? existing.get()
                    : new RailReturn(
                            null,
                            null,
                            participant.id(),
                            message.messageId(),
                            message.returnId(),
                            message.originalTransactionId(),
                            fingerprint,
                            0,
                            message.currency(),
                            message.reason(),
                            "rejected",
                            "AM05",
                            faults.kinds(),
                            clock.instant());
        }
        faults.kinds().forEach(kind -> metrics.faultApplied(kind, "return"));
        RailReturn decided = transactions.execute(status -> {
            UUID transferId = uuid(message.originalTransactionId());
            Transfer transfer =
                    transferId == null ? null : transfers.lock(transferId).orElse(null);
            Long amount = Messages.minorUnits(message.amount());
            String rejection;
            if (transfer == null
                    || !participant.id().equals(transfer.creditorParticipant())
                    || !"settled".equals(transfer.status())) {
                rejection = "MS03";
            } else if (!"COP".equals(message.currency())) {
                rejection = "AM03";
            } else if (amount == null
                    || amount < 1
                    || amount > transfer.amount() - returns.settledAmount(transfer.id())) {
                rejection = "AM02";
            } else if (faults.has(Fault.REJECT)) {
                rejection = "MS03";
            } else {
                rejection = null;
            }
            RailReturn row = new RailReturn(
                    Ids.newId(),
                    transfer == null ? null : transfer.id(),
                    participant.id(),
                    message.messageId(),
                    message.returnId(),
                    message.originalTransactionId(),
                    fingerprint,
                    amount == null ? 0 : amount,
                    message.currency(),
                    message.reason(),
                    rejection == null ? "settled" : "rejected",
                    rejection,
                    faults.kinds(),
                    null);
            if (rejection == null) {
                positions.move(participant.id(), transfer.debtorParticipant(), "COP", amount);
            }
            returns.insert(row);
            if (rejection == null) {
                // The return's settlement, with the settlement date in force, under the lock a close waits for (ADR
                // 88).
                settlementDay.recordReturn(row.id(), settlementDay.dateForSettling());
            }
            return returns.byMessage(participant.id(), message.messageId()).orElseThrow();
        });
        metrics.returnResolved(decided.status(), decided.rejectionReason());
        return decided;
    }

    /** How one of the participant's operations stands: a transfer it received (pacs.008) or a return it sent (pacs.004). */
    public Optional<Answer> status(Participant participant, Messages.StatusQuery query) {
        if (Messages.PACS_004.equals(query.originalMessageName())) {
            return returns.byMessage(participant.id(), query.originalMessageId())
                    .map(found -> new Answer(
                            "settled".equals(found.status()) ? "ACSC" : "RJCT",
                            found.rejectionReason(),
                            "settled".equals(found.status()) ? found.receivedAt() : null,
                            found.messageId(),
                            Messages.PACS_004,
                            null,
                            found.originalTransactionId()));
        }
        UUID transferId = uuid(query.transactionId());
        Optional<Transfer> transfer = transferId == null
                ? Optional.empty()
                : transfers.find(transferId).filter(found -> participant.id().equals(found.creditorParticipant()));
        if (transfer.isEmpty()) {
            return Optional.empty();
        }
        Transfer found = transfer.get();
        if (found.isPending() && transfers.millisToDeadline(found.id()) < 0) {
            transfers.reject(
                    found.id(),
                    found.deliveredAt() == null || !found.deliveredAt().isBefore(found.deadlineAt()) ? "AB06" : "AB05");
            found = transfers.find(found.id()).orElseThrow();
        }
        String status = switch (found.status()) {
            case "settled" -> "ACSC";
            case "rejected" -> "RJCT";
            default -> "PDNG";
        };
        return Optional.of(new Answer(
                status,
                found.reason(),
                "settled".equals(found.status()) ? found.resolvedAt() : null,
                found.deliveryMessageId(),
                Messages.PACS_008,
                found.endToEndId(),
                found.id().toString()));
    }

    private static UUID uuid(String text) {
        try {
            return text == null ? null : UUID.fromString(text);
        } catch (IllegalArgumentException notOne) {
            return null;
        }
    }

    private static byte[] fingerprint(Messages.Return message) {
        String canonical = String.join(
                "\u001f",
                String.valueOf(message.returnId()),
                String.valueOf(message.originalTransactionId()),
                String.valueOf(message.amount()),
                String.valueOf(message.currency()),
                String.valueOf(message.reason()));
        try {
            return MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
