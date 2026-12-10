package com.iamcesarcuellar.ledger.testing;

import com.iamcesarcuellar.ledger.payments.KeyType;
import com.iamcesarcuellar.ledger.payments.StatusReason;
import com.iamcesarcuellar.ledger.payments.rail.RailAnswer;
import com.iamcesarcuellar.ledger.payments.rail.simulator.RailMessages;
import com.iamcesarcuellar.ledger.payments.rail.simulator.RailSignatures;
import com.iamcesarcuellar.ledger.simulator.messages.Messages;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * The rail's side of an incoming payment, played by the test (ADR 130): it writes the messages the simulated rail sends
 * (a pacs.008 that delivers a transfer, a pacs.002 that tells how it settled) with the simulator's own writer, signs them
 * with the participant's key as the rail does (ADR 42, 174), and posts them to the ledger's rail endpoints over HTTP. What
 * it delivers is recorded in {@link TestRail}, so that the ledger's status queries get the rail's answer.
 */
public final class TestRailDesk {

    /** The participant of the simulated rail that sends the test payments, as the simulator's external one. */
    public static final String PAYER_PARTICIPANT = "900001";

    /** A transfer the rail delivers to a participant of the ledger. */
    public record Transfer(
            String participantId,
            String transactionId,
            String messageId,
            String endToEndId,
            long amount,
            Instant acceptedAt,
            KeyType keyType,
            String keyValue,
            String creditorAccount,
            String creditorName,
            String reference) {

        /** The same transfer with another amount: the same identifier with other content (AM05 at the ledger). */
        public Transfer withAmount(long other) {
            return new Transfer(
                    participantId,
                    transactionId,
                    messageId,
                    endToEndId,
                    other,
                    acceptedAt,
                    keyType,
                    keyValue,
                    creditorAccount,
                    creditorName,
                    reference);
        }
    }

    private TestRailDesk() {}

    /** A new transfer to a key of the rail's directory, as a payer orders it now. */
    public static Transfer order(KeyType type, String value, long amount) {
        TestRail rail = TestApplication.bean(TestRail.class);
        TestRail.DirectoryEntry entry = rail.resolve(type, value)
                .orElseThrow(() -> new AssertionError("The rail's directory has no key " + type + " " + value));
        String id = UUID.randomUUID().toString().replace("-", "");
        return new Transfer(
                entry.participantId(),
                "TX" + id.substring(0, 30),
                "MSG" + id.substring(0, 29),
                "E2E" + id.substring(2, 31),
                amount,
                TestApplication.CLOCK.instant(),
                type,
                value,
                entry.accountReference(),
                entry.holderName(),
                "REF-" + id.substring(0, 8));
    }

    /** Delivers the transfer to the ledger (pacs.008, signed); the answer's body is the ledger's pacs.002. */
    public static Api.Reply deliver(Transfer transfer) {
        TestApplication.bean(TestRail.class)
                .delivered(new TestRail.Delivered(
                        transfer.participantId(),
                        transfer.transactionId(),
                        transfer.messageId(),
                        transfer.endToEndId(),
                        transfer.amount(),
                        RailAnswer.Outcome.PENDING,
                        null,
                        null));
        return post(transfer.participantId(), "/rail/v1/transfers", message(transfer));
    }

    /** The transfer as the rail delivers it (pacs.008), unsigned. */
    public static byte[] message(Transfer transfer) {
        return Messages.transfer(
                new Messages.Delivery(
                        transfer.messageId(),
                        transfer.transactionId(),
                        transfer.endToEndId(),
                        transfer.amount(),
                        "COP",
                        transfer.acceptedAt(),
                        "Synthetic payer",
                        "0000000000000000000001",
                        PAYER_PARTICIPANT,
                        transfer.participantId(),
                        transfer.creditorName(),
                        transfer.creditorAccount(),
                        transfer.keyType().name().toLowerCase(Locale.ROOT),
                        transfer.keyValue(),
                        transfer.reference()),
                TestApplication.CLOCK.instant());
    }

    /** Whether the ledger's answer to a delivery accepted the transfer (ACCP), and its reason when it did not. */
    public static String decision(Api.Reply answer) {
        Messages.Status status = Messages.readStatus(answer.bytes());
        if (status == null) {
            return "none (" + answer.status() + " " + answer.text() + ")";
        }
        return status.status() + (status.reason() == null ? "" : " " + status.reason());
    }

    /** The rail settles the transfer and tells the ledger (pacs.002 ACSC, signed). */
    public static Api.Reply settle(Transfer transfer) {
        Instant at = TestApplication.CLOCK.instant();
        TestApplication.bean(TestRail.class)
                .decideTransfer(transfer.transactionId(), RailAnswer.Outcome.SETTLED, null, at);
        return post(transfer.participantId(), "/rail/v1/status-reports", status(transfer, "ACSC", null, at));
    }

    /** The rail settles the transfer but its notice never reaches the ledger: only a status query will tell. */
    public static void settleSilently(Transfer transfer) {
        TestApplication.bean(TestRail.class)
                .decideTransfer(
                        transfer.transactionId(), RailAnswer.Outcome.SETTLED, null, TestApplication.CLOCK.instant());
    }

    /** The rail does not settle the transfer and tells the ledger why (pacs.002 RJCT, signed). */
    public static Api.Reply reject(Transfer transfer, StatusReason reason) {
        TestApplication.bean(TestRail.class)
                .decideTransfer(transfer.transactionId(), RailAnswer.Outcome.REJECTED, reason, null);
        return post(transfer.participantId(), "/rail/v1/status-reports", status(transfer, "RJCT", reason.name(), null));
    }

    /** The rail's notice about the transfer, posted as it is, whatever the rail recorded (for repeated and early ones). */
    public static Api.Reply notice(Transfer transfer, String status, String reason) {
        Instant at = TestApplication.CLOCK.instant();
        return post(
                transfer.participantId(),
                "/rail/v1/status-reports",
                status(transfer, status, reason, "ACSC".equals(status) ? at : null));
    }

    private static byte[] status(Transfer transfer, String status, String reason, Instant settledAt) {
        String id = UUID.randomUUID().toString().replace("-", "");
        return Messages.status(
                "STS" + id.substring(0, 29),
                TestApplication.CLOCK.instant(),
                transfer.messageId(),
                "pacs.008.001.08",
                transfer.endToEndId(),
                transfer.transactionId(),
                status,
                reason,
                settledAt);
    }

    /** Posts a message of the rail, signed with the participant's key. */
    public static Api.Reply post(String participantId, String path, byte[] body) {
        return send(
                path, body, TestApplication.bean(RailSignatures.class).signRequest(participantId, "POST", path, body));
    }

    /**
     * Posts a message as {@code participantId}, signed as the rail signs but with a key of its own that the ledger never
     * received (ADR 174): what someone who is not a participant of the rail could send.
     */
    public static Api.Reply postAsStranger(String participantId, String path, byte[] body) {
        byte[] strangersKey = RailSignatures.keyBytes(RailSignatures.newKey());
        RailSignatures strangers = new RailSignatures(
                participant -> Optional.of(strangersKey.clone()), Duration.ofMinutes(1), TestApplication.CLOCK);
        return send(path, body, strangers.signRequest(participantId, "POST", path, body));
    }

    /** Posts a message with the signature given, whatever it signed: a test's own. */
    public static Api.Reply send(String path, byte[] body, RailSignatures.Signature signature) {
        return Api.anonymous()
                .request("POST", path)
                .body(body)
                .contentType(RailMessages.MEDIA_TYPE)
                .header(RailSignatures.PARTICIPANT_HEADER, signature.participant())
                .header(RailSignatures.TIMESTAMP_HEADER, signature.timestamp())
                .header(RailSignatures.SIGNATURE_HEADER, signature.value())
                .send();
    }
}
