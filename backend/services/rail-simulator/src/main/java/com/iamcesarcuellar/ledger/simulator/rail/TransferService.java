package com.iamcesarcuellar.ledger.simulator.rail;

import com.iamcesarcuellar.ledger.common.ids.Ids;
import com.iamcesarcuellar.ledger.common.problem.CommonProblems;
import com.iamcesarcuellar.ledger.common.problem.InvalidField;
import com.iamcesarcuellar.ledger.simulator.SimulatorProperties;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Payments sent from the simulated external participant, to a key or to the content of a QR code. The rail takes
 * the order, resolves the key in its directory and, unless it refuses the order on its own (a key that does not
 * resolve, AC03; an amount over the limit or not positive, AM02; a currency other than COP, AM03), hands it to the
 * processor. The payer's end-to-end identifier makes the order idempotent: the same identifier and content answer
 * the same transfer, other content is AM05.
 */
@Service
public class TransferService {

    private static final Set<String> KEY_TYPES = Set.of("document", "mobile", "email", "alphanumeric", "merchant_code");

    /** A payment to send: to a key, or to a QR code's content; {@code amount} in minor units of COP. */
    public record Order(
            String keyType,
            String keyValue,
            String qr,
            Long amount,
            String payerName,
            String payerAccount,
            String endToEndId) {}

    private final TransferRepository transfers;
    private final DirectoryRepository directory;
    private final FaultRepository faults;
    private final TransferProcessor processor;
    private final SimulatorMetrics metrics;
    private final SimulatorProperties properties;
    private final Clock clock;

    public TransferService(
            TransferRepository transfers,
            DirectoryRepository directory,
            FaultRepository faults,
            TransferProcessor processor,
            SimulatorMetrics metrics,
            SimulatorProperties properties,
            Clock clock) {
        this.transfers = transfers;
        this.directory = directory;
        this.faults = faults;
        this.processor = processor;
        this.metrics = metrics;
        this.properties = properties;
        this.clock = clock;
    }

    public Transfer send(Order order) {
        String channel;
        String keyType;
        String keyValue;
        Long amount = order.amount();
        String reference = null;
        String currency = "COP";
        if (order.qr() != null && !order.qr().isBlank()) {
            QrReader.Content code = QrReader.read(order.qr());
            if (code.problem() != null) {
                throw RailProblems.qrCodeInvalid(code.problem());
            }
            keyType = code.keyType();
            keyValue = code.keyValue();
            currency = code.currency() == null ? "" : code.currency();
            if ("dynamic".equals(code.initiation())) {
                if (amount != null && !amount.equals(code.amount())) {
                    throw RailProblems.qrCodeInvalid("amount_mismatch");
                }
                amount = code.amount();
                reference = code.reference();
                channel = "dynamic_qr";
            } else {
                channel = "static_qr";
            }
        } else {
            keyType = order.keyType() == null ? "" : order.keyType().strip();
            keyValue = order.keyValue() == null ? "" : order.keyValue().strip();
            if (!KEY_TYPES.contains(keyType) || keyValue.isEmpty()) {
                throw CommonProblems.invalidRequest(List.of(new InvalidField(
                        "#/key", "NotNull", "A payment names a key (its type and value) or a QR code.")));
            }
            channel = "key";
        }
        if (amount == null) {
            throw CommonProblems.invalidRequest(List.of(new InvalidField(
                    "#/amount",
                    "NotNull",
                    "A payment to a key or to a static QR code says how much, in minor units of COP.")));
        }
        String payerName = blankOr(order.payerName(), "Synthetic payer");
        String payerAccount = blankOr(order.payerAccount(), "SIM-EXT-0001");
        String endToEndId = blankOr(
                order.endToEndId(),
                "E2E" + Ids.newId().toString().replace("-", "").substring(0, 29));
        if (endToEndId.length() > 35) {
            throw CommonProblems.invalidRequest(List.of(
                    new InvalidField("#/endToEndId", "Size", "An end-to-end identifier has at most 35 characters.")));
        }
        byte[] fingerprint =
                fingerprint(keyType, keyValue, amount, currency, reference, payerName, payerAccount, channel);
        String external = properties.externalParticipant();
        Optional<Transfer> existing = transfers.byEndToEnd(external, endToEndId);
        if (existing.isPresent()) {
            return same(existing.get(), fingerprint);
        }

        Optional<DirectoryKey> key = directory.active(keyType, keyValue);
        String rejection = amount < 1 || amount > properties.maxAmount()
                ? "AM02"
                : !"COP".equals(currency) ? "AM03" : key.isEmpty() ? "AC03" : null;
        AppliedFaults applied = rejection == null ? faults.take(Fault.KINDS, clock.instant()) : AppliedFaults.NONE;
        Transfer transfer = new Transfer(
                Ids.newId(),
                external,
                key.map(DirectoryKey::participantId).orElse(null),
                endToEndId,
                TransferProcessor.messageId(),
                TransferProcessor.messageId(),
                fingerprint,
                amount,
                currency,
                keyType,
                keyValue,
                key.map(DirectoryKey::accountReference).orElse(null),
                key.map(DirectoryKey::holderName).orElse(null),
                payerName,
                payerAccount,
                reference,
                channel,
                rejection == null ? "pending" : "rejected",
                rejection,
                applied.kinds(),
                null,
                null,
                null,
                null,
                null,
                null,
                null);
        if (!transfers.insert(transfer, properties.transferTimeout().toMillis())) {
            return same(transfers.byEndToEnd(external, endToEndId).orElseThrow(), fingerprint);
        }
        metrics.transferAccepted(channel);
        if (rejection != null) {
            metrics.transferResolved("rejected", rejection, Duration.ZERO);
        } else {
            processor.start(transfer.id(), applied);
        }
        return transfers.find(transfer.id()).orElseThrow();
    }

    private static Transfer same(Transfer existing, byte[] fingerprint) {
        if (!MessageDigest.isEqual(existing.fingerprint(), fingerprint)) {
            throw RailProblems.endToEndIdReused();
        }
        return existing;
    }

    private static byte[] fingerprint(String... parts) {
        try {
            return MessageDigest.getInstance("SHA-256")
                    .digest(String.join("\u001f", parts).getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static byte[] fingerprint(
            String keyType,
            String keyValue,
            long amount,
            String currency,
            String reference,
            String payerName,
            String payerAccount,
            String channel) {
        return fingerprint(
                keyType,
                keyValue,
                Long.toString(amount),
                currency,
                reference == null ? "" : reference,
                payerName,
                payerAccount,
                channel);
    }

    private static String blankOr(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.strip();
    }

    public Optional<Transfer> find(UUID id) {
        return transfers.find(id);
    }
}
