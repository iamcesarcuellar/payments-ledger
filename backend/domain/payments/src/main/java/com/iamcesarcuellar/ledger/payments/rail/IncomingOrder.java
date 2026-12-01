package com.iamcesarcuellar.ledger.payments.rail;

import java.time.Instant;
import java.util.UUID;

/**
 * An order the rail delivered to one of the ledger's participants, as the adapter read it. {@code amount} is in
 * minor units of {@code currency}, empty when the message's amount could not be read as one; {@code fingerprint}
 * is SHA-256 of everything the order says, so that the same transaction identifier with other content is told
 * apart from a repetition.
 */
public record IncomingOrder(
        UUID organizationId,
        String participantId,
        String transactionId,
        String messageId,
        String endToEndId,
        Instant orderedAt,
        Long amount,
        String currency,
        String keyType,
        String keyValue,
        String creditorAccount,
        String debtorName,
        String debtorAccount,
        String debtorParticipant,
        String reference,
        byte[] fingerprint) {}
