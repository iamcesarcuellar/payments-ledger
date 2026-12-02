package com.iamcesarcuellar.ledger.ledger.internal;

import com.iamcesarcuellar.ledger.common.ids.Actors;
import com.iamcesarcuellar.ledger.ledger.Seals;
import com.iamcesarcuellar.ledger.ledger.internal.CanonicalForm.SealHeader;
import com.iamcesarcuellar.ledger.ledger.internal.CanonicalForm.SealedEntry;
import com.iamcesarcuellar.ledger.ledger.internal.CanonicalForm.SealedLine;
import com.iamcesarcuellar.ledger.ledger.internal.SealRepository.Head;
import com.iamcesarcuellar.ledger.ledger.internal.SealRepository.StoredSeal;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import java.io.ByteArrayOutputStream;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Seals and verifies the ledger (ADR 106 to 109). A seal is one short transaction of its own: it locks the
 * organization's chain head, reads the entries no seal holds that its statement sees (oldest identifier first, at most
 * the configured size), writes the seal with the digest of each entry's canonical form, its totals and its chained
 * fingerprint, places each entry in it, moves the head and writes the seal's event into the outbox. It reads entries
 * without locking them and takes no lock of the money path, so no payment, payout or entry ever waits for a seal.
 *
 * <p>Verifying reads one organization in one snapshot and recomputes everything from the entries as they are now: each
 * entry's digest, each seal's digest of digests and chained fingerprint, the numbers and links of the chain, its totals
 * and which entries the database places in each seal.
 */
@Service
@EnableConfigurationProperties(SealSettings.class)
public class SealService implements Seals {

    private static final Logger log = LoggerFactory.getLogger(SealService.class);
    private static final int MAX_FINDINGS = 100;
    /** One call seals at most this many seals; what is left waits for the next call or the job's next run. */
    private static final int MAX_SEALS_PER_CALL = 50;

    private final SealRepository seals;
    private final LedgerEvents events;
    private final TransactionTemplate writes;
    private final TransactionTemplate snapshot;
    private final MeterRegistry meters;
    private final ObservationRegistry observations;
    private final Clock clock;
    private final SealSettings settings;

    public SealService(
            SealRepository seals,
            LedgerEvents events,
            PlatformTransactionManager transactionManager,
            MeterRegistry meters,
            ObservationRegistry observations,
            Clock clock,
            SealSettings settings) {
        this.seals = seals;
        this.events = events;
        this.writes = new TransactionTemplate(transactionManager);
        this.snapshot = new TransactionTemplate(transactionManager);
        this.snapshot.setReadOnly(true);
        this.snapshot.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        this.meters = meters;
        this.observations = observations;
        this.clock = clock;
        this.settings = settings;
    }

    @Override
    public List<Seal> sealPending(UUID organizationId, UUID sealedBy) {
        List<Seal> made = new ArrayList<>();
        for (int round = 0; round < MAX_SEALS_PER_CALL; round++) {
            Optional<Seal> seal = Observation.createNotStarted("ledger.seals.seal", observations)
                    .contextualName("seal entries")
                    .observe(() -> writes.execute(status -> sealOnce(organizationId, sealedBy)));
            if (seal == null || seal.isEmpty()) {
                break;
            }
            made.add(seal.get());
            if (seal.get().entryCount() < settings.maxEntries()) {
                break;
            }
        }
        return made;
    }

    private Optional<Seal> sealOnce(UUID organizationId, UUID sealedBy) {
        seals.ensureChain(organizationId);
        Head head = seals.lockChain(organizationId);
        List<SealedEntry> entries = seals.unsealed(organizationId, settings.maxEntries());
        if (entries.isEmpty()) {
            return Optional.empty();
        }
        Instant sealedAt = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        if (head.lastSealedAt() != null && sealedAt.isBefore(head.lastSealedAt())) {
            sealedAt = head.lastSealedAt();
        }
        long number = head.lastNumber() + 1;
        ByteArrayOutputStream digests = new ByteArrayOutputStream(32 * entries.size());
        Map<String, long[]> sums = new TreeMap<>();
        List<UUID> entryIds = new ArrayList<>(entries.size());
        int lines = 0;
        int late = 0;
        for (SealedEntry entry : entries) {
            digests.writeBytes(CanonicalForm.digest(CanonicalForm.entry(entry)));
            entryIds.add(entry.id());
            lines += entry.lines().size();
            for (SealedLine line : entry.lines()) {
                long[] sum = sums.computeIfAbsent(line.currency(), currency -> new long[2]);
                sum["debit".equals(line.side()) ? 0 : 1] += line.amount();
            }
            if (isLate(entry.recordedAt(), head.lastSealedAt())) {
                late++;
            }
        }
        List<CanonicalForm.Total> totals = sums.entrySet().stream()
                .map(sum -> new CanonicalForm.Total(sum.getKey(), sum.getValue()[0], sum.getValue()[1]))
                .toList();
        byte[] entryDigests = digests.toByteArray();
        byte[] entriesSha256 = CanonicalForm.sha256(entryDigests);
        SealHeader header = new SealHeader(
                organizationId,
                number,
                head.lastSha256(),
                sealedAt,
                sealedBy,
                entries.size(),
                lines,
                entryIds.getFirst(),
                entryIds.getLast(),
                totals,
                entriesSha256);
        byte[] chainSha256 = CanonicalForm.digest(CanonicalForm.seal(header));
        seals.insertSeal(
                organizationId,
                number,
                head.lastSha256(),
                sealedAt,
                sealedBy,
                entries.size(),
                lines,
                entryIds,
                entryDigests,
                entriesSha256,
                chainSha256);
        seals.insertMembers(organizationId, number, entryIds);
        seals.insertTotals(organizationId, number, totals);
        seals.advance(organizationId, number, chainSha256, sealedAt);
        Seal seal = new Seal(
                organizationId,
                number,
                CanonicalForm.VERSION,
                sealedAt,
                sealedBy,
                entries.size(),
                lines,
                entryIds.getFirst(),
                entryIds.getLast(),
                totals.stream()
                        .map(total -> new Seals.Total(total.currency(), total.debits(), total.credits()))
                        .toList(),
                CanonicalForm.hex(entriesSha256),
                CanonicalForm.hex(head.lastSha256()),
                CanonicalForm.hex(chainSha256));
        events.sealed(seal);
        counted(seal, late);
        log.info(
                "Sealed {} entries of organization {} in seal {} ({})",
                entries.size(),
                organizationId,
                number,
                seal.sha256());
        return Optional.of(seal);
    }

    private boolean isLate(Instant recordedAt, Instant previousSealedAt) {
        return previousSealedAt != null && recordedAt.isBefore(previousSealedAt.minus(settings.lateEntryMargin()));
    }

    private void counted(Seal seal, int late) {
        org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                new org.springframework.transaction.support.TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        Counter.builder("ledger.seals.created")
                                .description(
                                        "Seals made, by who asked for them: system (the worker's job), person or token")
                                .tag("sealed.by", Actors.kindOf(seal.sealedBy()).code())
                                .register(meters)
                                .increment();
                        DistributionSummary.builder("ledger.seals.entries")
                                .description("Entries in each seal made")
                                .register(meters)
                                .record(seal.entryCount());
                        if (late > 0) {
                            Counter.builder("ledger.seals.entries.late")
                                    .description(
                                            "Entries sealed after the seal before theirs was made by more than the "
                                                    + "margin (shown as warnings by the verification)")
                                    .register(meters)
                                    .increment(late);
                        }
                    }
                });
    }

    @Override
    public List<UUID> organizationsWaiting() {
        return snapshot.execute(status -> seals.organizationsWaiting());
    }

    @Override
    public Waiting waiting(UUID organizationId) {
        SealRepository.Waiting waiting = snapshot.execute(status -> seals.waiting(organizationId));
        return new Waiting(waiting.entries(), waiting.lines(), waiting.oldest());
    }

    @Override
    public Waiting waitingSince(UUID organizationId, Instant before) {
        SealRepository.Waiting waiting = snapshot.execute(status -> seals.waitingBefore(organizationId, before));
        return new Waiting(waiting.entries(), waiting.lines(), waiting.oldest());
    }

    @Override
    public Waiting waitingEverywhere() {
        SealRepository.Waiting waiting = snapshot.execute(status -> seals.waitingEverywhere());
        return new Waiting(waiting.entries(), waiting.lines(), waiting.oldest());
    }

    @Override
    public List<Verification> verifyAll() {
        List<UUID> organizations = snapshot.execute(status -> seals.organizations());
        List<Verification> results = new ArrayList<>();
        for (UUID organizationId : organizations == null ? List.<UUID>of() : organizations) {
            results.add(verify(organizationId));
        }
        return results;
    }

    @Override
    public Verification verify(UUID organizationId) {
        Verification verification = Observation.createNotStarted("ledger.seals.verify", observations)
                .contextualName("verify seals")
                .observe(() -> snapshot.execute(status -> verifyIn(organizationId)));
        Counter.builder("ledger.seals.verifications")
                .description("Verifications of an organization's chain of seals, by result: intact or broken")
                .tag("result", verification.intact() ? "intact" : "broken")
                .register(meters)
                .increment();
        if (!verification.intact()) {
            log.warn("The seals of organization {} do not match: {}", organizationId, verification.firstMismatch());
        }
        return verification;
    }

    private Verification verifyIn(UUID organizationId) {
        List<StoredSeal> stored = seals.seals(organizationId, null, Integer.MAX_VALUE, false);
        Map<Long, List<CanonicalForm.Total>> totals = seals.totals(
                organizationId, stored.stream().map(StoredSeal::number).toList());
        List<Mismatch> mismatches = new ArrayList<>();
        List<Warning> warnings = new ArrayList<>();
        byte[] previousChain = null;
        Instant previousSealedAt = null;
        long expected = 1;
        long entries = 0;
        long lines = 0;
        for (StoredSeal seal : stored) {
            long number = seal.number();
            if (number != expected) {
                add(
                        mismatches,
                        new Mismatch(
                                number,
                                "chain_broken",
                                null,
                                "Seal " + expected + (expected == number - 1 ? " is" : " to " + (number - 1) + " are")
                                        + " missing before seal " + number + "."));
            }
            if (!MessageDigest.isEqual(seal.previousSha256(), previousChain)) {
                add(
                        mismatches,
                        new Mismatch(
                                number,
                                "chain_broken",
                                null,
                                "Seal " + number + " does not name the fingerprint of the seal before it."));
            }
            List<CanonicalForm.Total> sealTotals = totals.getOrDefault(number, List.of());
            if (!MessageDigest.isEqual(CanonicalForm.sha256(seal.entryDigests()), seal.entriesSha256())) {
                add(
                        mismatches,
                        new Mismatch(
                                number,
                                "seal_altered",
                                null,
                                "The digests seal " + number
                                        + " keeps of its entries do not give its fingerprint of entries."));
            }
            SealHeader header = new SealHeader(
                    organizationId,
                    number,
                    seal.previousSha256(),
                    seal.sealedAt(),
                    seal.sealedBy(),
                    seal.entryCount(),
                    seal.lineCount(),
                    seal.firstEntryId(),
                    seal.lastEntryId(),
                    sealTotals,
                    seal.entriesSha256());
            if (seal.formatVersion() != CanonicalForm.VERSION) {
                add(
                        mismatches,
                        new Mismatch(
                                number,
                                "seal_altered",
                                null,
                                "Seal " + number + " says it uses canonical form " + seal.formatVersion()
                                        + ", which this version " + "does not know."));
            } else if (!MessageDigest.isEqual(CanonicalForm.digest(CanonicalForm.seal(header)), seal.chainSha256())) {
                add(
                        mismatches,
                        new Mismatch(
                                number,
                                "seal_altered",
                                null,
                                "The fields of seal " + number + " no longer give its fingerprint."));
            }
            Map<UUID, SealedEntry> current = seals.entries(seal.entryIds());
            Map<String, long[]> sums = new TreeMap<>();
            for (int index = 0; index < seal.entryIds().size(); index++) {
                UUID entryId = seal.entryIds().get(index);
                SealedEntry entry = current.get(entryId);
                if (entry == null) {
                    add(
                            mismatches,
                            new Mismatch(
                                    number,
                                    "entry_missing",
                                    entryId,
                                    "Entry " + entryId + " of seal " + number + " is no longer in the ledger."));
                    continue;
                }
                byte[] digest = CanonicalForm.digest(CanonicalForm.entry(entry));
                byte[] kept = index * 32 + 32 <= seal.entryDigests().length
                        ? Arrays.copyOfRange(seal.entryDigests(), index * 32, index * 32 + 32)
                        : new byte[0];
                if (!MessageDigest.isEqual(digest, kept)) {
                    add(
                            mismatches,
                            new Mismatch(
                                    number,
                                    "entry_changed",
                                    entryId,
                                    "Entry " + entryId + " of seal " + number + " is not as it was sealed."));
                }
                for (SealedLine line : entry.lines()) {
                    long[] sum = sums.computeIfAbsent(line.currency(), currency -> new long[2]);
                    sum["debit".equals(line.side()) ? 0 : 1] += line.amount();
                }
                entries++;
                lines += entry.lines().size();
                if (isLate(entry.recordedAt(), previousSealedAt) && warnings.size() < MAX_FINDINGS) {
                    warnings.add(new Warning(number, "late_entry", entryId, entry.recordedAt(), previousSealedAt));
                }
            }
            List<CanonicalForm.Total> recomputed = sums.entrySet().stream()
                    .map(sum -> new CanonicalForm.Total(sum.getKey(), sum.getValue()[0], sum.getValue()[1]))
                    .toList();
            if (!recomputed.equals(sealTotals)) {
                add(
                        mismatches,
                        new Mismatch(
                                number,
                                "totals_changed",
                                null,
                                "What the entries of seal " + number + " move is not what the seal kept."));
            }
            Set<UUID> listed = new HashSet<>(seal.entryIds());
            Set<UUID> placed = new HashSet<>(seals.members(organizationId, number));
            for (UUID entryId : placed) {
                if (!listed.contains(entryId)) {
                    add(
                            mismatches,
                            new Mismatch(
                                    number,
                                    "entry_extra",
                                    entryId,
                                    "Entry " + entryId + " is placed in seal " + number
                                            + " but the seal does not list it."));
                }
            }
            for (UUID entryId : listed) {
                if (!placed.contains(entryId)) {
                    add(
                            mismatches,
                            new Mismatch(
                                    number,
                                    "entry_unplaced",
                                    entryId,
                                    "Seal " + number + " lists entry " + entryId
                                            + " but the ledger no longer places it there."));
                }
            }
            previousChain = seal.chainSha256();
            previousSealedAt = seal.sealedAt();
            expected = number + 1;
        }
        Optional<Head> head = seals.head(organizationId);
        long lastNumber = stored.isEmpty() ? 0 : stored.getLast().number();
        if (head.isPresent()
                && (head.get().lastNumber() != lastNumber
                        || !MessageDigest.isEqual(head.get().lastSha256(), previousChain))) {
            add(
                    mismatches,
                    new Mismatch(
                            lastNumber,
                            "head_mismatch",
                            null,
                            "The organization's chain says its last seal is "
                                    + head.get().lastNumber() + ", but the last seal kept is " + lastNumber + "."));
        }
        SealRepository.Waiting waiting = seals.waiting(organizationId);
        return new Verification(
                organizationId,
                clock.instant(),
                mismatches.isEmpty(),
                stored.size(),
                entries,
                lines,
                stored.isEmpty() ? null : lastNumber,
                CanonicalForm.hex(previousChain),
                mismatches.isEmpty() ? null : mismatches.getFirst(),
                List.copyOf(mismatches),
                List.copyOf(warnings),
                new Waiting(waiting.entries(), waiting.lines(), waiting.oldest()));
    }

    private static void add(List<Mismatch> mismatches, Mismatch mismatch) {
        if (mismatches.size() < MAX_FINDINGS) {
            mismatches.add(mismatch);
        }
    }

    /** The organization's seals, newest first, below {@code before} when given; and one seal with its entries. */
    public List<StoredSeal> page(UUID organizationId, Long before, int limit) {
        return snapshot.execute(status -> seals.seals(organizationId, before, limit, true));
    }

    public Map<Long, List<Seals.Total>> totals(UUID organizationId, List<Long> numbers) {
        Map<Long, List<CanonicalForm.Total>> totals = snapshot.execute(status -> seals.totals(organizationId, numbers));
        Map<Long, List<Seals.Total>> answer = new TreeMap<>();
        if (totals != null) {
            totals.forEach((number, items) -> answer.put(
                    number,
                    items.stream()
                            .map(total -> new Seals.Total(total.currency(), total.debits(), total.credits()))
                            .toList()));
        }
        return answer;
    }

    public Optional<StoredSeal> find(UUID organizationId, long number) {
        return snapshot.execute(status -> seals.seal(organizationId, number));
    }

    public Optional<Head> head(UUID organizationId) {
        return snapshot.execute(status -> seals.head(organizationId));
    }
}
