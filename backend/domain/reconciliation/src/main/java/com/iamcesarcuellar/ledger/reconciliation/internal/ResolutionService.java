package com.iamcesarcuellar.ledger.reconciliation.internal;

import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.SecurityTrail;
import com.iamcesarcuellar.ledger.identity.TokenCreators;
import com.iamcesarcuellar.ledger.ledger.Entry;
import com.iamcesarcuellar.ledger.ledger.EntryKind;
import com.iamcesarcuellar.ledger.ledger.Ledger;
import com.iamcesarcuellar.ledger.ledger.NewEntry;
import com.iamcesarcuellar.ledger.ledger.NewLine;
import com.iamcesarcuellar.ledger.ledger.Origin;
import com.iamcesarcuellar.ledger.ledger.Side;
import com.iamcesarcuellar.ledger.reconciliation.DifferenceType;
import com.iamcesarcuellar.ledger.reconciliation.ReconciliationProblems;
import com.iamcesarcuellar.ledger.reconciliation.internal.DifferenceRepository.Difference;
import com.iamcesarcuellar.ledger.reconciliation.internal.DifferenceRepository.HistoryEvent;
import com.iamcesarcuellar.ledger.reconciliation.internal.ReconciliationParticipantRepository.Participant;
import com.iamcesarcuellar.ledger.reconciliation.internal.ResolutionRepository.Resolution;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Resolving a difference with an adjusting entry, by two people (ADR 94, 95). Nobody types accounts or amounts: the
 * difference fixes them. A positive difference (the rail says there is more) debits the rail clearing account (1100)
 * and credits unidentified rail funds (2800): someone's money the ledger has not identified, never income. A negative
 * one (the rail says there is less) debits reconciliation adjustments (5300) and credits 1100: the organization bears the
 * shortfall until it recovers it. A late difference undoes an earlier adjustment with the inverse of its entry, on the
 * same two accounts. After the entry, the ledger and the file say the same of that element.
 *
 * <p>A member with {@code reconciliation.resolve} proposes, with a note; another member with
 * {@code reconciliation.approve} approves (the entry is recorded in that same transaction, through the ledger's public
 * entry point, with the resolution as its origin) or rejects with a note. Whoever proposed never decides, and the database
 * refuses it too; whoever proposed may withdraw. Rejected or withdrawn, the difference stays open and takes another
 * proposal. Every change locks the organization's reconciliation row first, so that it never crosses a reconciliation
 * that closes the same difference (ADR 99).
 */
@Service
public class ResolutionService {

    /** The adjusting entry a difference has: its two accounts and its amount. */
    public record PlannedEntry(UUID debitAccount, UUID creditAccount, long amount) {}

    private final ReconciliationParticipantRepository participants;
    private final DifferenceRepository differences;
    private final ResolutionRepository resolutions;
    private final SettlementFileRepository files;
    private final ClearingAccounts accounts;
    private final Ledger ledger;
    private final ReconciliationEvents events;
    private final ReconciliationMetrics metrics;
    private final ObservationRegistry observations;
    private final Clock clock;
    private final ObjectProvider<TokenCreators> tokenCreators;
    private final ObjectProvider<SecurityTrail> securityTrail;

    /**
     * The creators of tokens and the security trail are identity's, served by the API alone: the worker builds this
     * service for what the system closes on its own, and decides nothing a person decides.
     */
    public ResolutionService(
            ReconciliationParticipantRepository participants,
            DifferenceRepository differences,
            ResolutionRepository resolutions,
            SettlementFileRepository files,
            ClearingAccounts accounts,
            Ledger ledger,
            ReconciliationEvents events,
            ReconciliationMetrics metrics,
            ObservationRegistry observations,
            Clock clock,
            ObjectProvider<TokenCreators> tokenCreators,
            ObjectProvider<SecurityTrail> securityTrail) {
        this.tokenCreators = tokenCreators;
        this.securityTrail = securityTrail;
        this.participants = participants;
        this.differences = differences;
        this.resolutions = resolutions;
        this.files = files;
        this.accounts = accounts;
        this.ledger = ledger;
        this.events = events;
        this.metrics = metrics;
        this.observations = observations;
        this.clock = clock;
    }

    /** Proposes the difference's adjusting entry, in the caller's transaction (the one its idempotency key opened). */
    @Transactional
    public Resolution propose(ActiveOrganization active, UUID differenceId, String note) {
        active.require(Permission.RECONCILIATION_RESOLVE);
        return Observation.createNotStarted("ledger.reconciliation.propose", observations)
                .contextualName("propose an adjustment")
                .observe(() -> {
                    Participant participant = lockOrganization(active);
                    Difference difference = differences
                            .find(active.organizationId(), differenceId)
                            .flatMap(found -> differences.lock(found.id()))
                            .orElseThrow(ReconciliationProblems::differenceNotFound);
                    if (!difference.isOpen()) {
                        throw ReconciliationProblems.differenceNotOpen(difference.id(), difference.closedHow());
                    }
                    Optional<Resolution> pending = resolutions.pendingOf(difference.id());
                    if (pending.isPresent()) {
                        throw ReconciliationProblems.resolutionPending(
                                difference.id(), pending.get().id());
                    }
                    PlannedEntry entry = plan(active.organizationId(), difference);
                    Instant now = now();
                    Resolution resolution = new Resolution(
                            Ids.newId(now),
                            active.organizationId(),
                            difference.id(),
                            ResolutionRepository.PENDING,
                            difference.amount(),
                            entry.amount(),
                            entry.debitAccount(),
                            entry.creditAccount(),
                            active.actorId(),
                            now,
                            note,
                            null,
                            null,
                            null,
                            null,
                            null,
                            null);
                    resolutions.insert(resolution);
                    differences.insertEvent(new HistoryEvent(
                            Ids.newId(now), difference.id(), "proposed", active.actorId(), resolution.id(), null, now));
                    events.proposed(participant.clearingAccount(), resolution);
                    metrics.resolution("proposed");
                    return resolution;
                });
    }

    /**
     * Approves another member's proposal: records the adjusting entry in this same transaction and closes the difference.
     * If the ledger refuses the entry, nothing is approved.
     */
    @Transactional
    public Resolution approve(ActiveOrganization active, UUID resolutionId, String note) {
        active.require(Permission.RECONCILIATION_APPROVE);
        return Observation.createNotStarted("ledger.reconciliation.approve", observations)
                .contextualName("approve an adjustment")
                .observe(() -> {
                    Participant participant = lockOrganizationOf(active);
                    Resolution resolution = pendingResolution(active, resolutionId);
                    if (samePerson(active, resolution.proposedBy())) {
                        throw ReconciliationProblems.ownProposal(resolution.id());
                    }
                    Difference difference =
                            differences.lock(resolution.differenceId()).orElseThrow();
                    if (!difference.isOpen()) {
                        throw ReconciliationProblems.differenceNotOpen(difference.id(), difference.closedHow());
                    }
                    Entry entry = ledger.record(new NewEntry(
                            active.organizationId(),
                            EntryKind.RECONCILIATION_ADJUSTMENT,
                            description(active.organizationId(), difference),
                            active.actorId(),
                            new Origin(Origin.RECONCILIATION_RESOLUTION, resolution.id()),
                            List.of(
                                    new NewLine(
                                            resolution.debitAccount(),
                                            Side.DEBIT,
                                            resolution.amount(),
                                            ClearingAccounts.CURRENCY),
                                    new NewLine(
                                            resolution.creditAccount(),
                                            Side.CREDIT,
                                            resolution.amount(),
                                            ClearingAccounts.CURRENCY))));
                    Instant now = clock.instant();
                    Instant stamp = now();
                    resolutions.approved(resolution.id(), active.actorId(), note, entry.id(), entry.recordedAt(), now);
                    differences.close(difference.id(), "adjusted", null, now);
                    differences.insertEvent(new HistoryEvent(
                            Ids.newId(stamp),
                            difference.id(),
                            "approved",
                            active.actorId(),
                            resolution.id(),
                            null,
                            stamp));
                    differences.insertEvent(new HistoryEvent(
                            Ids.newId(stamp.plusMillis(1)),
                            difference.id(),
                            "closed",
                            active.actorId(),
                            resolution.id(),
                            "adjusted",
                            stamp.plusMillis(1)));
                    events.approved(participant.clearingAccount(), resolution, entry.id(), active.actorId());
                    securityTrail.getObject().adjustmentDecided(active, resolution.id(), true);
                    events.closed(
                            participant.clearingAccount(),
                            difference,
                            "adjusted",
                            null,
                            resolution.id(),
                            entry.id(),
                            null);
                    metrics.resolution(ResolutionRepository.APPROVED);
                    metrics.differenceClosed(difference.type(), "adjusted");
                    metrics.adjustment(otherSide(active.organizationId(), resolution), resolution.amount());
                    return resolutions
                            .find(active.organizationId(), resolution.id())
                            .orElseThrow();
                });
    }

    /** Rejects another member's proposal, with a note: the difference stays open and takes another proposal. */
    @Transactional
    public Resolution reject(ActiveOrganization active, UUID resolutionId, String note) {
        active.require(Permission.RECONCILIATION_APPROVE);
        Participant participant = lockOrganizationOf(active);
        Resolution resolution = pendingResolution(active, resolutionId);
        if (samePerson(active, resolution.proposedBy())) {
            throw ReconciliationProblems.ownProposal(resolution.id());
        }
        Instant now = now();
        resolutions.decided(
                resolution.id(), ResolutionRepository.REJECTED, active.actorId(), note, null, clock.instant());
        differences.insertEvent(new HistoryEvent(
                Ids.newId(now), resolution.differenceId(), "rejected", active.actorId(), resolution.id(), null, now));
        events.rejectedAdjustment(participant.clearingAccount(), resolution, active.actorId());
        securityTrail.getObject().adjustmentDecided(active, resolution.id(), false);
        metrics.resolution(ResolutionRepository.REJECTED);
        return resolutions.find(active.organizationId(), resolution.id()).orElseThrow();
    }

    /**
     * Whether the member deciding is the one behind the proposal: its proposer, or the creator of the API token that
     * proposed it. The dual approval is by two people (ADR 95, 102); the database refuses the first case too.
     */
    private boolean samePerson(ActiveOrganization active, UUID proposedBy) {
        if (proposedBy.equals(active.actorId())) {
            return true;
        }
        TokenCreators creators = tokenCreators.getIfAvailable();
        return creators != null
                && creators.creatorOf(active.organizationId(), proposedBy)
                        .map(active.actorId()::equals)
                        .orElse(false);
    }

    /** Withdraws one's own proposal: the difference stays open and takes another proposal. */
    @Transactional
    public Resolution withdraw(ActiveOrganization active, UUID resolutionId) {
        active.require(Permission.RECONCILIATION_RESOLVE);
        Participant participant = lockOrganizationOf(active);
        Resolution resolution = pendingResolution(active, resolutionId);
        if (!resolution.proposedBy().equals(active.actorId())) {
            throw ReconciliationProblems.notTheProposer(resolution.id());
        }
        Instant now = now();
        resolutions.decided(
                resolution.id(), ResolutionRepository.WITHDRAWN, active.actorId(), null, null, clock.instant());
        differences.insertEvent(new HistoryEvent(
                Ids.newId(now), resolution.differenceId(), "withdrawn", active.actorId(), resolution.id(), null, now));
        events.withdrawn(participant.clearingAccount(), resolution);
        metrics.resolution(ResolutionRepository.WITHDRAWN);
        return resolutions.find(active.organizationId(), resolution.id()).orElseThrow();
    }

    /**
     * The adjusting entry the difference has: positive, 1100 against 2800; negative, 5300 against 1100; a late difference
     * that undoes an adjustment, the inverse of that adjustment's entry.
     */
    public PlannedEntry plan(UUID organizationId, Difference difference) {
        long amount = Math.abs(difference.amount());
        if (DifferenceType.LATE.code().equals(difference.type()) && difference.undoesId() != null) {
            Optional<Resolution> undone = resolutions.approvedOf(difference.undoesId());
            if (undone.isPresent()) {
                return new PlannedEntry(
                        undone.get().creditAccount(), undone.get().debitAccount(), amount);
            }
        }
        UUID clearing = accounts.clearing(organizationId).orElseThrow();
        if (difference.amount() > 0) {
            return new PlannedEntry(
                    clearing, accounts.unidentifiedFunds(organizationId).orElseThrow(), amount);
        }
        return new PlannedEntry(accounts.adjustments(organizationId).orElseThrow(), clearing, amount);
    }

    private Participant lockOrganization(ActiveOrganization active) {
        return participants.lock(active.organizationId()).orElseThrow(ReconciliationProblems::differenceNotFound);
    }

    /**
     * The same lock, for a decision on an adjustment: an organization that was never reconciled has no adjustment, so
     * the one asked for is not found.
     */
    private Participant lockOrganizationOf(ActiveOrganization active) {
        return participants.lock(active.organizationId()).orElseThrow(ReconciliationProblems::resolutionNotFound);
    }

    private Resolution pendingResolution(ActiveOrganization active, UUID resolutionId) {
        Resolution resolution = resolutions
                .lock(active.organizationId(), resolutionId)
                .orElseThrow(ReconciliationProblems::resolutionNotFound);
        if (!resolution.isPending()) {
            throw ReconciliationProblems.resolutionNotPending(resolution.id(), resolution.status());
        }
        return resolution;
    }

    /** The entry's description: what it settles, never a note (notes may name people). */
    private String description(UUID organizationId, Difference difference) {
        Integer sequence = files.find(organizationId, difference.fileId())
                .map(file -> file.sequence())
                .orElse(null);
        String what = difference.reference() == null
                ? "a ledger line without a rail reference"
                : "rail reference " + difference.reference();
        String text = "Reconciliation adjustment: " + difference.type().replace('_', ' ') + " of " + what
                + (sequence == null ? "" : " (settlement file " + sequence + ")");
        return text.length() <= 200 ? text : text.substring(0, 200).strip();
    }

    /** The account on the other side of the clearing account: what the metric of adjustments is told by. */
    private String otherSide(UUID organizationId, Resolution resolution) {
        UUID clearing = accounts.clearing(organizationId).orElseThrow();
        UUID other =
                clearing.equals(resolution.debitAccount()) ? resolution.creditAccount() : resolution.debitAccount();
        if (other.equals(accounts.unidentifiedFunds(organizationId).orElse(null))) {
            return "unidentified_rail_funds";
        }
        return other.equals(accounts.adjustments(organizationId).orElse(null)) ? "reconciliation_adjustments" : "other";
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MILLIS);
    }
}
