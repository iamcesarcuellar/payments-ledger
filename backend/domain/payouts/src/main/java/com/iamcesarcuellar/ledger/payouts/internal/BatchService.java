package com.iamcesarcuellar.ledger.payouts.internal;

import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.payments.RailParticipants;
import com.iamcesarcuellar.ledger.payouts.BatchStatus;
import com.iamcesarcuellar.ledger.payouts.Cutoff;
import com.iamcesarcuellar.ledger.payouts.PayoutStatus;
import com.iamcesarcuellar.ledger.payouts.PayoutsProblems;
import com.iamcesarcuellar.ledger.payouts.bank.PayoutBank;
import com.iamcesarcuellar.ledger.payouts.bank.PayoutBank.BatchFile;
import com.iamcesarcuellar.ledger.payouts.bank.PayoutBank.BatchToPay;
import com.iamcesarcuellar.ledger.payouts.bank.PayoutBank.PayoutToPay;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Batches of payouts (ADR 61, 72). A cut takes the organization's requested payouts that it sees when it begins (those
 * whose request has committed by then), in order of arrival, and makes one batch of them; only when they are more than
 * the size of a batch does it make more, each of at most that size. A payout whose request commits after the cut began
 * waits for the next one, however close it came; with nothing requested no batch is made. Each batch is written with its
 * file, built once and kept with its SHA-256: downloading a batch's file always gives the same bytes. Each batch is one
 * short transaction that locks, in order, the organization's batch counter and the payouts it takes (ADR 66), so that
 * requesting or cancelling while a cut runs neither duplicates nor loses a payout, and never leaves a cancelled payout in
 * a batch.
 */
@Service
public class BatchService {

    private static final ZoneId COLOMBIA = ZoneId.of("America/Bogota");

    /** A batch with its payouts and the files of the bank that answered them. */
    public record BatchDetail(Batch batch, List<PayoutService.PayoutDetail> payouts, List<BankFile> answers) {}

    /** A page of batches and, when more remain, the identifier the next page starts after. */
    public record BatchPage(List<Batch> items, UUID nextAfter) {}

    private final BatchRepository batches;
    private final PayoutRepository payouts;
    private final DestinationRepository destinations;
    private final BankFileRepository files;
    private final PayoutService payoutService;
    private final RailParticipants participants;
    private final PayoutBank bank;
    private final PayoutsMetrics metrics;
    private final PayoutEvents events;
    private final PayoutsProperties properties;
    private final ObservationRegistry observations;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public BatchService(
            BatchRepository batches,
            PayoutRepository payouts,
            DestinationRepository destinations,
            BankFileRepository files,
            PayoutService payoutService,
            RailParticipants participants,
            PayoutBank bank,
            PayoutsMetrics metrics,
            PayoutEvents events,
            PayoutsProperties properties,
            ObservationRegistry observations,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.batches = batches;
        this.payouts = payouts;
        this.destinations = destinations;
        this.files = files;
        this.payoutService = payoutService;
        this.participants = participants;
        this.bank = bank;
        this.metrics = metrics;
        this.events = events;
        this.properties = properties;
        this.observations = observations;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /** Closes the batch now, for a member: every payout requested so far goes into a batch. */
    public List<Batch> closeNow(ActiveOrganization active) {
        active.require(Permission.PAYOUT_BATCHES_CLOSE);
        return cut(active.organizationId(), Cutoff.MANUAL, active.actorId());
    }

    /**
     * Cuts the organization's requested payouts into batches: those it sees requested now, read once, oldest first, in one
     * batch, or in batches of at most {@code batchSize} when they are more. The organization's participant in the simulator
     * is learned next, outside any transaction, and only when there is something to cut: a cut with nothing requested asks
     * the simulator nothing, and cannot fail for its sake.
     */
    public List<Batch> cut(UUID organizationId, Cutoff cutoff, UUID closedBy) {
        return Observation.createNotStarted("ledger.payouts.batches.cut", observations)
                .contextualName("cut payout batches")
                .lowCardinalityKeyValue("cutoff", cutoff.code())
                .observe(() -> {
                    // One reading of what is requested: what commits after it waits for the next cut (ADR 72).
                    List<UUID> seen = payouts.requestedIds(organizationId);
                    if (seen.isEmpty()) {
                        return List.<Batch>of();
                    }
                    String participantId = participants.ensureEnrolled(organizationId);
                    List<Batch> made = new ArrayList<>();
                    for (int from = 0; from < seen.size(); from += properties.batchSize()) {
                        List<UUID> chunk = seen.subList(from, Math.min(seen.size(), from + properties.batchSize()));
                        Batch batch = transactions.execute(
                                status -> one(organizationId, cutoff, closedBy, participantId, chunk));
                        if (batch != null) {
                            made.add(batch);
                        }
                    }
                    return made;
                });
    }

    /**
     * One batch of the cut, in a transaction of its own, with those of {@code chosen} that are still requested once
     * locked; null when none is (all of them were cancelled meanwhile, or another cut took them).
     */
    private Batch one(UUID organizationId, Cutoff cutoff, UUID closedBy, String participantId, List<UUID> chosen) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        int last = batches.lockCounter(organizationId, now);
        List<Payout> taken = payouts.lockRequested(organizationId, chosen);
        if (taken.isEmpty()) {
            return null;
        }
        int number = last + 1;
        UUID batchId = Ids.newId(now);
        Map<UUID, Destination> named = destinations.find(
                organizationId,
                taken.stream().map(Payout::destinationId).distinct().toList());
        List<PayoutToPay> toPay = new ArrayList<>(taken.size());
        long sum = 0;
        for (Payout payout : taken) {
            Destination destination = named.get(payout.destinationId());
            toPay.add(new PayoutToPay(
                    payout.id(),
                    toPay.size() + 1,
                    payout.amount(),
                    destination.bankCode(),
                    destination.accountType(),
                    destination.accountNumber(),
                    destination.holderName(),
                    destination.documentType(),
                    destination.documentNumber()));
            sum = Math.addExact(sum, payout.amount());
        }
        String messageId = batchId.toString().replace("-", "");
        BatchFile file = bank.batchFile(new BatchToPay(
                messageId, number, participantId, now, LocalDate.ofInstant(now, COLOMBIA), "COP", sum, toPay));
        Batch batch = new Batch(
                batchId,
                organizationId,
                number,
                BatchStatus.CLOSED,
                cutoff,
                closedBy,
                now,
                participantId,
                "COP",
                taken.size(),
                sum,
                messageId,
                file.name(),
                file.type(),
                sha256(file.content()),
                file.content().length,
                0,
                null,
                null,
                null,
                null,
                null,
                0,
                null);
        batches.insert(batch, file.content());
        batches.advanceCounter(organizationId, number, now);
        for (int index = 0; index < toPay.size(); index++) {
            PayoutToPay payout = toPay.get(index);
            payouts.batched(payout.payoutId(), batchId, payout.position(), now);
            events.changed(taken.get(index), PayoutStatus.BATCHED, batchId, payout.position(), null, null, null);
            metrics.step(PayoutStatus.BATCHED, null);
        }
        files.ensureCursor(organizationId, participantId, now);
        metrics.batchCut(cutoff, taken.size(), sum);
        return batch;
    }

    @Transactional(readOnly = true)
    public BatchPage list(ActiveOrganization active, BatchStatus status, UUID after, int limit) {
        active.require(Permission.PAYOUTS_VIEW);
        List<Batch> rows = batches.page(active.organizationId(), status, after, limit + 1);
        List<Batch> items = rows.size() <= limit ? rows : List.copyOf(rows.subList(0, limit));
        return new BatchPage(
                items, rows.size() <= limit ? null : items.getLast().id());
    }

    @Transactional(readOnly = true)
    public BatchDetail get(ActiveOrganization active, UUID batchId) {
        active.require(Permission.PAYOUTS_VIEW);
        UUID organizationId = active.organizationId();
        Batch batch = batches.find(organizationId, batchId).orElseThrow(PayoutsProblems::batchNotFound);
        return new BatchDetail(
                batch,
                payoutService.describe(organizationId, payouts.ofBatch(batchId, false)),
                files.filesAbout(batchId));
    }

    /**
     * The batch's file, the same bytes every time, with the batch it belongs to. It carries the holders' documents and
     * bank account numbers, so it asks for the permission that closes batches, not the one that only reads them.
     */
    @Transactional(readOnly = true)
    public Download file(ActiveOrganization active, UUID batchId) {
        active.require(Permission.PAYOUT_BATCHES_CLOSE);
        UUID organizationId = active.organizationId();
        Batch batch = batches.find(organizationId, batchId).orElseThrow(PayoutsProblems::batchNotFound);
        return new Download(batch, batches.file(organizationId, batchId).orElseThrow());
    }

    /** A batch's file and its batch. */
    public record Download(Batch batch, byte[] content) {}

    static byte[] sha256(byte[] content) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(content);
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
