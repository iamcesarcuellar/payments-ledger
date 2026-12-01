package com.iamcesarcuellar.ledger.simulator.bank;

import com.iamcesarcuellar.ledger.common.ids.Ids;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The simulated bank's business day (ADR 63). Its date moves only when someone closes the day, from Monday to Friday;
 * the bank models no holidays. Closing the day of date D, in one transaction that holds the calendar exclusively:
 *
 * <ol>
 *   <li>the payouts paid at an earlier close and due to come back at this one are returned: each client's account goes
 *       up by their amounts, and one camt.054 per client lists them in its outbox;</li>
 *   <li>the status reports held for this close (late reports) are published;</li>
 *   <li>the batches received on D or before and not decided yet are decided in order of arrival and, inside each, in the
 *       order of its file, with rules that give the same result for the same data: a destination bank outside the
 *       directory is RC01; an account number ending in 0001 is AC01, in 0004 AC04 and in 0006 AC06; a client's account
 *       without enough balance is AM04; any other transaction is paid, and its amount leaves the client's account. A paid
 *       transaction to an account ending in 0090 is returned at the next close with AC04, and, under the fault
 *       return_paid, every transaction a batch paid is returned at the next close with MS03. Each batch's pain.002 is
 *       published in the client's outbox, unless a fault holds it: late (published at the next close), lost (published
 *       when the client asks about the batch) or duplicate (published twice, as two files with the same message);</li>
 *   <li>the date moves to the next weekday.</li>
 * </ol>
 *
 * A batch that arrives while a close runs waits for it and is dated the next business day, so it waits for the next
 * close.
 */
@Service
public class BankDay {

    private static final Logger log = LoggerFactory.getLogger(BankDay.class);

    public static final String LATE_REPORT = "late_report";
    public static final String DUPLICATE_REPORT = "duplicate_report";
    public static final String LOST_REPORT = "lost_report";
    public static final String RETURN_PAID = "return_paid";
    public static final List<String> FAULTS = List.of(LATE_REPORT, DUPLICATE_REPORT, LOST_REPORT, RETURN_PAID);

    private final BankRepository bank;
    private final BankMetrics metrics;
    private final TransactionTemplate transactions;
    private final Clock clock;

    public BankDay(
            BankRepository bank, BankMetrics metrics, PlatformTransactionManager transactionManager, Clock clock) {
        this.bank = bank;
        this.metrics = metrics;
        this.transactions = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    /** Closes the current business day and answers what the close did. */
    public BankRepository.DayClose close() {
        BankRepository.DayClose close = transactions.execute(status -> closeDay());
        metrics.dayClosed();
        log.info(
                "Bank day {} closed: {} batches, {} paid, {} rejected, {} returned, {} files published; next day {}",
                close.businessDate(),
                close.batches(),
                close.paid(),
                close.rejected(),
                close.returned(),
                close.published(),
                close.nextDate());
        return close;
    }

    private BankRepository.DayClose closeDay() {
        LocalDate date = bank.lockBusinessDate();
        LocalDate next = nextWeekday(date);
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        int published = 0;

        // 1. Returns due at this close, one notice per client.
        Map<String, List<BankMessages.Returned>> returnsByClient = new LinkedHashMap<>();
        for (BankRepository.Transaction due : bank.lockReturnsDue(date)) {
            bank.returned(due.id(), date);
            bank.credit(due.participantId(), due.amount(), now);
            returnsByClient
                    .computeIfAbsent(due.participantId(), client -> new ArrayList<>())
                    .add(new BankMessages.Returned(
                            due.instructionId(), due.endToEndId(), due.amount(), due.returnReason()));
            metrics.returned(due.returnReason());
        }
        int returned = 0;
        for (Map.Entry<String, List<BankMessages.Returned>> client : returnsByClient.entrySet()) {
            String accountNumber = bank.account(client.getKey()).orElseThrow().accountNumber();
            String messageId = Ids.newId(now).toString().replace("-", "");
            byte[] notice = BankMessages.returnNotice(messageId, now, accountNumber, date, client.getValue());
            bank.insertFile(
                    Ids.newId(now),
                    client.getKey(),
                    "published",
                    BankMessages.CAMT_054,
                    messageId,
                    BankDesk.sha256(notice),
                    notice,
                    date,
                    now,
                    null,
                    bank.nextSequence(client.getKey(), now),
                    null,
                    false,
                    List.of());
            metrics.filePublished(BankMessages.CAMT_054, "close");
            published++;
            returned += client.getValue().size();
        }

        // 2. Late reports whose close has come.
        for (BankRepository.File late : bank.lateDue(date)) {
            bank.publish(late.id(), bank.nextSequence(late.participantId(), now), now);
            metrics.filePublished(late.fileType(), "late");
            published++;
        }

        // 3. The batches of the day, in order of arrival.
        Set<String> directory = bank.directory().stream()
                .map(BankRepository.DestinationBank::code)
                .collect(java.util.stream.Collectors.toSet());
        int batches = 0;
        int paid = 0;
        int rejected = 0;
        for (BankRepository.Batch batch : bank.lockPending(date)) {
            List<String> faults = bank.takeFaults(now);
            faults.forEach(metrics::faultApplied);
            List<BankMessages.Decision> decisions = new ArrayList<>();
            for (BankRepository.Transaction transaction : bank.transactionsOf(batch.id())) {
                String reason = rejection(transaction, directory);
                if (reason == null && !bank.debit(batch.participantId(), transaction.amount(), now)) {
                    reason = "AM04";
                }
                if (reason == null) {
                    String returnReason = transaction.accountNumber().endsWith("0090")
                            ? "AC04"
                            : faults.contains(RETURN_PAID) ? "MS03" : null;
                    bank.paid(transaction.id(), date, returnReason == null ? null : next, returnReason);
                    paid++;
                    metrics.decided("paid", null);
                } else {
                    bank.rejected(transaction.id(), date, reason);
                    rejected++;
                    metrics.decided("rejected", reason);
                }
                decisions.add(new BankMessages.Decision(
                        transaction.instructionId(),
                        transaction.endToEndId(),
                        reason == null,
                        reason,
                        transaction.amount()));
            }
            String messageId = Ids.newId(now).toString().replace("-", "");
            byte[] report = BankMessages.statusReport(
                    messageId,
                    now,
                    batch.messageId(),
                    batch.paymentInfoId(),
                    batch.transactionCount(),
                    batch.controlSum(),
                    decisions);
            byte[] sha256 = BankDesk.sha256(report);
            boolean lost = faults.contains(LOST_REPORT);
            boolean late = !lost && faults.contains(LATE_REPORT);
            int copies = faults.contains(DUPLICATE_REPORT) ? 2 : 1;
            for (int copy = 0; copy < copies; copy++) {
                Long sequence = lost || late ? null : bank.nextSequence(batch.participantId(), now);
                bank.insertFile(
                        Ids.newId(now),
                        batch.participantId(),
                        "published",
                        BankMessages.PAIN_002,
                        messageId,
                        sha256,
                        report,
                        date,
                        now,
                        batch.id(),
                        sequence,
                        late ? next : null,
                        lost,
                        faults);
                if (sequence != null) {
                    metrics.filePublished(BankMessages.PAIN_002, copy == 0 ? "close" : "duplicate");
                    published++;
                }
            }
            bank.processed(batch.id(), date, now);
            batches++;
        }

        // 4. The next business day.
        bank.advance(next, now);
        BankRepository.DayClose close =
                new BankRepository.DayClose(date, next, now, batches, paid, rejected, returned, published);
        bank.recordClose(close);
        return close;
    }

    /** Why the bank rejects a transaction on its own data, or null when nothing in it stops the payment. */
    static String rejection(BankRepository.Transaction transaction, Set<String> directory) {
        if (!directory.contains(transaction.creditorBank())) {
            return "RC01";
        }
        String account = transaction.accountNumber();
        if (account.endsWith("0001")) {
            return "AC01";
        }
        if (account.endsWith("0004")) {
            return "AC04";
        }
        if (account.endsWith("0006")) {
            return "AC06";
        }
        return null;
    }

    static LocalDate nextWeekday(LocalDate date) {
        LocalDate next = date.plusDays(1);
        while (next.getDayOfWeek() == DayOfWeek.SATURDAY || next.getDayOfWeek() == DayOfWeek.SUNDAY) {
            next = next.plusDays(1);
        }
        return next;
    }
}
