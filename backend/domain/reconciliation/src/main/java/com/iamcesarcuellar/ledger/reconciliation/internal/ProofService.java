package com.iamcesarcuellar.ledger.reconciliation.internal;

import com.iamcesarcuellar.ledger.ledger.LedgerTurnover;
import com.iamcesarcuellar.ledger.reconciliation.internal.DifferenceRepository.Totals;
import com.iamcesarcuellar.ledger.reconciliation.internal.ReconciliationParticipantRepository.Participant;
import com.iamcesarcuellar.ledger.reconciliation.internal.SettlementFileRepository.SettlementFile;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * The proof of balance (ADR 96): for an organization, at every moment, the balance of its rail clearing account in the
 * ledger equals the closing balance of the last reconciled file, plus what is in transit, minus what the open differences
 * add up to (each with its sign). In transit is what the ledger recorded in the account after that file's cut and is not
 * matched yet: the ledger's lines after the cut, less the adjustments and the lines matched or explained since. What the
 * equality leaves over is not one more difference: it is what nothing explains, and it must be zero; anything else is a
 * defect of the product.
 *
 * <p>The ledger's figures (the balance and the lines on both sides of the cut) come from one statement of the database;
 * reconciliation's own figures are read under the organization's lock (a reconciliation) or in the same snapshot (a
 * read of the proof in a repeatable-read transaction), so that all of them belong to one moment.
 */
@Service
public class ProofService {

    /**
     * The proof: the ledger's balance of the clearing account, the last reconciled file's closing balance and cut, what is
     * in transit, the open differences (how many and what they add up to) and what nothing explains.
     */
    public record Proof(
            boolean hasFile,
            SettlementFile file,
            long ledgerBalance,
            long closingBalance,
            long inTransit,
            long openCount,
            long openAmount,
            long unexplained,
            Instant checkedAt) {}

    private final SettlementFileRepository files;
    private final LedgerLineRepository ledgerLines;
    private final DifferenceRepository differences;
    private final ResolutionRepository resolutions;
    private final LedgerTurnover turnover;
    private final Clock clock;

    public ProofService(
            SettlementFileRepository files,
            LedgerLineRepository ledgerLines,
            DifferenceRepository differences,
            ResolutionRepository resolutions,
            LedgerTurnover turnover,
            Clock clock) {
        this.files = files;
        this.ledgerLines = ledgerLines;
        this.differences = differences;
        this.resolutions = resolutions;
        this.turnover = turnover;
        this.clock = clock;
    }

    /** The proof as of the organization's last reconciled file; before any file, what the ledger holds is all in transit. */
    public Proof current(Participant participant) {
        Optional<SettlementFile> last = files.lastReconciled(participant.organizationId());
        if (last.isEmpty()) {
            return beforeAnyFile(participant.organizationId(), participant.clearingAccount());
        }
        return compute(participant, last.get());
    }

    /**
     * The proof of an organization whose mailbox the ledger never read, so that reconciliation knows no participant of
     * it yet: with no file, what its clearing account holds is all in transit, as after the first read (ADR 295).
     */
    public Proof beforeAnyFile(UUID organizationId, UUID clearingAccount) {
        LedgerTurnover.Split split = turnover.split(organizationId, clearingAccount, clock.instant());
        long balance = split.debitBalance();
        return new Proof(false, null, balance, 0, balance, 0, 0, 0, clock.instant());
    }

    /** The proof as of the given file, the last reconciled one (or the one being reconciled, inside its transaction). */
    Proof compute(Participant participant, SettlementFile file) {
        Instant cut = file.periodTo();
        LedgerTurnover.Split split = turnover.split(participant.organizationId(), participant.clearingAccount(), cut);
        long ledgerFrom = split.debitsFrom() - split.creditsFrom();
        long adjustedFrom = resolutions.adjustedFrom(participant.organizationId(), cut);
        long attachedFrom = ledgerLines.attachedFrom(participant.organizationId(), cut);
        long inTransit = ledgerFrom - adjustedFrom - attachedFrom;
        Totals open = differences.open(participant.organizationId());
        long balance = split.debitBalance();
        long unexplained = balance - (file.closingBalance() + inTransit - open.amount());
        return new Proof(
                true,
                file,
                balance,
                file.closingBalance(),
                inTransit,
                open.count(),
                open.amount(),
                unexplained,
                clock.instant());
    }
}
