package com.iamcesarcuellar.ledger.reconciliation.rail;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Reconciliation's own view of the rail that sends settlement files, whatever the rail is (ADR 90). The only adapter is
 * the simulator of this repository ({@code rail.simulator}); nothing else in the module knows its messages, its
 * signatures or its address, so changing rails is writing another adapter. Every call goes over the network and may get
 * no answer: callers never hold a database transaction open while they wait, and an answer that never came is null,
 * never an exception.
 */
public interface SettlementFiles {

    /** The entries of the participant's mailbox after the cursor {@code after}, oldest first; null when the rail did not answer. */
    List<MailboxEntry> mailbox(String participantId, long after, int limit);

    /** One file's bytes; null when the rail did not answer or has no such file for the participant. */
    byte[] download(String participantId, String fileId);

    /** What a file says, or null when its bytes are not a settlement file this adapter reads. */
    Statement read(byte[] content);

    /** An entry of the mailbox: its place, the file it carries, its message identifier and the SHA-256 of its bytes. */
    record MailboxEntry(long sequence, String fileId, String messageId, String sha256, Instant publishedAt) {}

    /**
     * What a settlement file says: whose position it tells (the participant's identifier and its currency), its message
     * and number, its date and period, its balances, its totals as it states them, and its lines.
     */
    record Statement(
            String messageId,
            String participantId,
            String currency,
            int sequence,
            LocalDate settlementDate,
            Instant periodFrom,
            Instant periodTo,
            long openingBalance,
            long closingBalance,
            int statedEntries,
            int statedCredits,
            long statedCreditSum,
            int statedDebits,
            long statedDebitSum,
            boolean allInCurrency,
            List<Line> lines) {}

    /**
     * One line: a transfer the participant received (a credit, its reference the rail's transaction identifier) or a
     * return it sent (a debit, its reference the identifier the participant gave it), with its amount in minor units, its
     * settlement date and when the rail booked it.
     */
    record Line(
            int number,
            String direction,
            String kind,
            long amount,
            String reference,
            String endToEndId,
            String originalTransactionId,
            LocalDate settlementDate,
            Instant bookedAt) {}
}
