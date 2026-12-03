package com.iamcesarcuellar.ledger.simulator.rail;

import com.iamcesarcuellar.ledger.common.privacy.Masks;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * What the simulator's API shows. Holders' names are always masked, as a payer sees them; a document key's value and a
 * payer's account are masked as the ledger's API masks them (ADR 180). What a person types or pastes is taken whole.
 */
@Component
public class SimulatorViews {

    /** A key of the directory, with its holder's name masked. */
    public record KeyView(
            UUID id,
            String type,
            String value,
            String participantId,
            String participantName,
            String accountReference,
            String maskedName,
            boolean merchant,
            String status,
            Instant registeredAt,
            Instant cancelledAt) {}

    /** What resolving a key gives a payer before confirming. */
    public record Resolution(
            String type,
            String value,
            String participantId,
            String participantName,
            String accountReference,
            String maskedName,
            boolean merchant) {}

    /** What a QR code's content says, and the key it names when that key resolves. */
    public record QrView(
            boolean valid,
            boolean crcValid,
            String problem,
            String initiation,
            String keyType,
            String keyValue,
            Long amount,
            String currency,
            String reference,
            String merchantName,
            String merchantCity,
            String merchantCategory,
            Resolution resolution) {}

    /** A transfer, with the faults that hit it and every instant of its way. */
    public record TransferView(
            UUID id,
            String status,
            String reason,
            String channel,
            long amount,
            String currency,
            String keyType,
            String keyValue,
            String creditorParticipant,
            String creditorAccount,
            String creditorMaskedName,
            String debtorParticipant,
            String debtorName,
            String debtorAccount,
            String endToEndId,
            String reference,
            List<String> faults,
            String creditorAnswer,
            Instant acceptedAt,
            Instant deadlineAt,
            Instant deliveredAt,
            Instant answeredAt,
            Instant resolvedAt,
            Instant notifiedAt) {}

    private final ParticipantRepository participants;
    private final DirectoryRepository directory;

    public SimulatorViews(ParticipantRepository participants, DirectoryRepository directory) {
        this.participants = participants;
        this.directory = directory;
    }

    public KeyView key(DirectoryKey key) {
        return new KeyView(
                key.id(),
                key.type(),
                shown(key.type(), key.value()),
                key.participantId(),
                participantName(key.participantId()),
                key.accountReference(),
                Names.masked(key.holderName()),
                key.merchant(),
                key.status(),
                key.registeredAt(),
                key.cancelledAt());
    }

    public Resolution resolution(DirectoryKey key) {
        return new Resolution(
                key.type(),
                shown(key.type(), key.value()),
                key.participantId(),
                participantName(key.participantId()),
                key.accountReference(),
                Names.masked(key.holderName()),
                key.merchant());
    }

    public QrView qr(String content) {
        QrReader.Content code = QrReader.read(content);
        Resolution resolution = code.keyType() == null
                ? null
                : directory
                        .active(code.keyType(), code.keyValue())
                        .map(this::resolution)
                        .orElse(null);
        return new QrView(
                code.problem() == null,
                code.crcValid(),
                code.problem(),
                code.initiation(),
                code.keyType(),
                shown(code.keyType(), code.keyValue()),
                code.amount(),
                code.currency(),
                code.reference(),
                code.merchantName(),
                code.merchantCity(),
                code.merchantCategory(),
                resolution);
    }

    public TransferView transfer(Transfer transfer) {
        return new TransferView(
                transfer.id(),
                transfer.status(),
                transfer.reason(),
                transfer.channel(),
                transfer.amount(),
                transfer.currency(),
                transfer.keyType(),
                shown(transfer.keyType(), transfer.keyValue()),
                transfer.creditorParticipant(),
                transfer.creditorAccount(),
                transfer.creditorName() == null ? null : Names.masked(transfer.creditorName()),
                transfer.debtorParticipant(),
                transfer.debtorName(),
                Masks.masked(transfer.debtorAccount()),
                transfer.endToEndId(),
                transfer.reference(),
                transfer.faults(),
                transfer.creditorAnswer(),
                transfer.acceptedAt(),
                transfer.deadlineAt(),
                transfer.deliveredAt(),
                transfer.answeredAt(),
                transfer.resolvedAt(),
                transfer.notifiedAt());
    }

    private String participantName(String id) {
        Map<String, String> names = participants.all().stream()
                .collect(Collectors.toMap(Participant::id, Participant::name, (first, second) -> first));
        return names.get(id);
    }

    /** A key's value as shown: a document's masked, any other whole, since a payer types it to pay. */
    private static String shown(String type, String value) {
        return "document".equals(type) ? Masks.masked(value) : value;
    }
}
