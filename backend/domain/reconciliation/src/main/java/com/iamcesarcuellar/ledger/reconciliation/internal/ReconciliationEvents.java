package com.iamcesarcuellar.ledger.reconciliation.internal;

import com.iamcesarcuellar.ledger.common.events.EventCatalog;
import com.iamcesarcuellar.ledger.common.events.Outbox;
import com.iamcesarcuellar.ledger.reconciliation.internal.DifferenceRepository.Difference;
import com.iamcesarcuellar.ledger.reconciliation.internal.ResolutionRepository.Resolution;
import com.iamcesarcuellar.ledger.reconciliation.internal.SettlementFileRepository.Photo;
import com.iamcesarcuellar.ledger.reconciliation.internal.SettlementFileRepository.SettlementFile;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * The facts of reconciliation as events (ADR 98), each written into the outbox in the transaction of its fact: a file
 * received, rejected or reconciled; a difference opened or closed (by an adjustment, as late, or by a reversal); an
 * adjustment proposed, approved, rejected or withdrawn. They go to {@code ledger.reconciliation.v1}, keyed by the
 * organization's rail clearing account. Their bodies carry identifiers, statuses, types and amounts, never a note: notes
 * may name people.
 */
@Component
public class ReconciliationEvents {

    /** The body of {@code settlement_file.received}: a file kept, validated or waiting for the one before it. */
    public record FileReceived(
            UUID fileId,
            int sequence,
            LocalDate settlementDate,
            Instant periodFrom,
            Instant periodTo,
            long openingBalance,
            long closingBalance,
            int lineCount,
            long creditSum,
            long debitSum,
            String currency,
            String status,
            String sha256) {}

    /** The body of {@code settlement_file.rejected}: a file kept and never applied, and why. */
    public record FileRejected(UUID fileId, Integer sequence, LocalDate settlementDate, String reason, String sha256) {}

    /** The body of {@code settlement_file.reconciled}: the file applied, with its photo. */
    public record FileReconciled(
            UUID fileId,
            int sequence,
            LocalDate settlementDate,
            int matchedLines,
            Map<String, Integer> differencesOpened,
            long ledgerBalance,
            long closingBalance,
            long inTransit,
            long openAmount,
            long unexplained,
            String currency) {}

    /** The body of {@code reconciliation_difference.opened}. */
    public record DifferenceOpened(
            UUID differenceId,
            UUID fileId,
            String type,
            long amount,
            String currency,
            String reference,
            String cause,
            UUID undoesDifferenceId) {}

    /**
     * The body of {@code reconciliation_difference.closed}: how (adjusted, late or reversed), and the proposal it cancelled.
     * Its adjustment fields were called {@code resolutionId} and {@code cancelledResolutionId} before version 1 was frozen
     * (ADR 140); the readers of this repository take both names.
     */
    public record DifferenceClosed(
            UUID differenceId,
            UUID fileId,
            String type,
            long amount,
            String currency,
            String closedHow,
            Long lateByMs,
            UUID adjustmentId,
            UUID entryId,
            UUID cancelledAdjustmentId) {}

    /** The body of {@code reconciliation_adjustment.proposed}. */
    public record AdjustmentProposed(
            UUID adjustmentId,
            UUID differenceId,
            long amount,
            long effect,
            String currency,
            UUID debitAccountId,
            UUID creditAccountId,
            UUID proposedBy) {}

    /** The body of {@code reconciliation_adjustment.approved}: the entry it recorded. */
    public record AdjustmentApproved(
            UUID adjustmentId,
            UUID differenceId,
            UUID entryId,
            long amount,
            long effect,
            String currency,
            UUID debitAccountId,
            UUID creditAccountId,
            UUID proposedBy,
            UUID approvedBy) {}

    /** The body of {@code reconciliation_adjustment.rejected}. */
    public record AdjustmentRejected(UUID adjustmentId, UUID differenceId, UUID proposedBy, UUID rejectedBy) {}

    /** The body of {@code reconciliation_adjustment.withdrawn}. */
    public record AdjustmentWithdrawn(UUID adjustmentId, UUID differenceId, UUID proposedBy) {}

    static final String CURRENCY = "COP";

    private final Outbox outbox;

    public ReconciliationEvents(Outbox outbox) {
        this.outbox = outbox;
    }

    void received(UUID clearingAccount, SettlementFile file) {
        outbox.append(
                EventCatalog.SETTLEMENT_FILE_RECEIVED,
                file.organizationId(),
                clearingAccount,
                new FileReceived(
                        file.id(),
                        file.sequence(),
                        file.settlementDate(),
                        file.periodFrom(),
                        file.periodTo(),
                        file.openingBalance(),
                        file.closingBalance(),
                        file.lineCount(),
                        file.creditSum(),
                        file.debitSum(),
                        file.currency(),
                        file.status(),
                        HexFormat.of().formatHex(file.sha256())));
    }

    void rejected(UUID clearingAccount, SettlementFile file, String reason) {
        outbox.append(
                EventCatalog.SETTLEMENT_FILE_REJECTED,
                file.organizationId(),
                clearingAccount,
                new FileRejected(
                        file.id(),
                        file.sequence(),
                        file.settlementDate(),
                        reason,
                        HexFormat.of().formatHex(file.sha256())));
    }

    void reconciled(UUID clearingAccount, SettlementFile file, Photo photo, Map<String, Integer> opened) {
        outbox.append(
                EventCatalog.SETTLEMENT_FILE_RECONCILED,
                file.organizationId(),
                clearingAccount,
                new FileReconciled(
                        file.id(),
                        file.sequence(),
                        file.settlementDate(),
                        photo.matchedLines(),
                        opened,
                        photo.ledgerBalance(),
                        file.closingBalance(),
                        photo.inTransit(),
                        photo.openAmount(),
                        photo.unexplained(),
                        CURRENCY));
    }

    void opened(UUID clearingAccount, Difference difference) {
        outbox.append(
                EventCatalog.DIFFERENCE_OPENED,
                difference.organizationId(),
                clearingAccount,
                new DifferenceOpened(
                        difference.id(),
                        difference.fileId(),
                        difference.type(),
                        difference.amount(),
                        CURRENCY,
                        difference.reference(),
                        difference.cause(),
                        difference.undoesId()));
    }

    void closed(
            UUID clearingAccount,
            Difference difference,
            String how,
            Long lateByMs,
            UUID adjustmentId,
            UUID entryId,
            UUID cancelledAdjustmentId) {
        outbox.append(
                EventCatalog.DIFFERENCE_CLOSED,
                difference.organizationId(),
                clearingAccount,
                new DifferenceClosed(
                        difference.id(),
                        difference.fileId(),
                        difference.type(),
                        difference.amount(),
                        CURRENCY,
                        how,
                        lateByMs,
                        adjustmentId,
                        entryId,
                        cancelledAdjustmentId));
    }

    void proposed(UUID clearingAccount, Resolution resolution) {
        outbox.append(
                EventCatalog.ADJUSTMENT_PROPOSED,
                resolution.organizationId(),
                clearingAccount,
                new AdjustmentProposed(
                        resolution.id(),
                        resolution.differenceId(),
                        resolution.amount(),
                        resolution.effect(),
                        CURRENCY,
                        resolution.debitAccount(),
                        resolution.creditAccount(),
                        resolution.proposedBy()));
    }

    void approved(UUID clearingAccount, Resolution resolution, UUID entryId, UUID approvedBy) {
        outbox.append(
                EventCatalog.ADJUSTMENT_APPROVED,
                resolution.organizationId(),
                clearingAccount,
                new AdjustmentApproved(
                        resolution.id(),
                        resolution.differenceId(),
                        entryId,
                        resolution.amount(),
                        resolution.effect(),
                        CURRENCY,
                        resolution.debitAccount(),
                        resolution.creditAccount(),
                        resolution.proposedBy(),
                        approvedBy));
    }

    void rejectedAdjustment(UUID clearingAccount, Resolution resolution, UUID rejectedBy) {
        outbox.append(
                EventCatalog.ADJUSTMENT_REJECTED,
                resolution.organizationId(),
                clearingAccount,
                new AdjustmentRejected(
                        resolution.id(), resolution.differenceId(), resolution.proposedBy(), rejectedBy));
    }

    void withdrawn(UUID clearingAccount, Resolution resolution) {
        outbox.append(
                EventCatalog.ADJUSTMENT_WITHDRAWN,
                resolution.organizationId(),
                clearingAccount,
                new AdjustmentWithdrawn(resolution.id(), resolution.differenceId(), resolution.proposedBy()));
    }
}
