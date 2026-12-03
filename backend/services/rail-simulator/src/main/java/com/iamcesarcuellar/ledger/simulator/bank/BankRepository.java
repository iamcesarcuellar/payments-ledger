package com.iamcesarcuellar.ledger.simulator.bank;

import com.iamcesarcuellar.ledger.common.privacy.Masks;
import java.sql.Types;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** The simulated bank's state, in explicit SQL, all of it in the bank schema. */
@Repository
public class BankRepository {

    /** A client's account. */
    public record Account(
            String participantId,
            String participantName,
            String participantReference,
            String accountNumber,
            String currency,
            long balance,
            long lastSequence,
            Instant openedAt,
            Instant updatedAt) {}

    /** A deposit into a client's account. */
    public record Deposit(
            UUID id,
            String participantId,
            String reference,
            long amount,
            LocalDate businessDate,
            Instant depositedAt) {}

    /** A file the bank received or published, without its bytes. */
    public record File(
            UUID id,
            String participantId,
            String direction,
            String fileType,
            String messageId,
            byte[] sha256,
            int size,
            LocalDate businessDate,
            Instant createdAt,
            UUID batchId,
            Long sequence,
            Instant publishedAt,
            LocalDate publishOn,
            boolean withheld,
            List<String> faults) {}

    /** A batch the bank received, with how many of its transactions were paid, rejected and returned. */
    public record Batch(
            UUID id,
            String participantId,
            UUID fileId,
            String messageId,
            String paymentInfoId,
            LocalDate businessDate,
            Instant receivedAt,
            int transactionCount,
            long controlSum,
            String status,
            LocalDate processedOn,
            Instant processedAt,
            int paid,
            int rejected,
            int returned) {}

    /** A transaction of a batch. */
    public record Transaction(
            UUID id,
            UUID batchId,
            String participantId,
            int position,
            String instructionId,
            String endToEndId,
            long amount,
            String creditorBank,
            String accountType,
            String accountNumber,
            String creditorName,
            String creditorId,
            String status,
            String reason,
            LocalDate decidedOn,
            LocalDate returnDueOn,
            String returnReason,
            LocalDate returnedOn) {

        /** The transaction as the bank's console shows it: the account and the creditor's document masked (ADR 180). */
        public Transaction masked() {
            return new Transaction(
                    id,
                    batchId,
                    participantId,
                    position,
                    instructionId,
                    endToEndId,
                    amount,
                    creditorBank,
                    accountType,
                    Masks.masked(accountNumber),
                    creditorName,
                    Masks.masked(creditorId),
                    status,
                    reason,
                    decidedOn,
                    returnDueOn,
                    returnReason,
                    returnedOn);
        }
    }

    /** A closed day and what its close did. */
    public record DayClose(
            LocalDate businessDate,
            LocalDate nextDate,
            Instant closedAt,
            int batches,
            int paid,
            int rejected,
            int returned,
            int published) {}

    private static final String FILE_COLUMNS = """
            SELECT id, participant_id, direction, file_type, message_id, sha256, octet_length(content) AS size, business_date,
                   created_at, batch_id, sequence, published_at, publish_on, withheld, faults
            FROM bank.files
            """;

    private static final RowMapper<File> FILE = (rs, row) -> new File(
            rs.getObject("id", UUID.class),
            rs.getString("participant_id"),
            rs.getString("direction"),
            rs.getString("file_type"),
            rs.getString("message_id"),
            rs.getBytes("sha256"),
            rs.getInt("size"),
            BankSql.date(rs, "business_date"),
            BankSql.instant(rs, "created_at"),
            rs.getObject("batch_id", UUID.class),
            rs.getObject("sequence", Long.class),
            BankSql.instant(rs, "published_at"),
            BankSql.date(rs, "publish_on"),
            rs.getBoolean("withheld"),
            BankSql.strings(rs, "faults"));

    private static final String ACCOUNT_COLUMNS = """
            SELECT a.participant_id, p.name, p.reference, a.account_number, a.currency, a.balance, a.last_sequence, a.opened_at,
                   a.updated_at
            FROM bank.accounts a JOIN rail.participants p ON p.id = a.participant_id
            """;

    private static final RowMapper<Account> ACCOUNT = (rs, row) -> new Account(
            rs.getString("participant_id"),
            rs.getString("name"),
            rs.getString("reference"),
            rs.getString("account_number"),
            rs.getString("currency"),
            rs.getLong("balance"),
            rs.getLong("last_sequence"),
            BankSql.instant(rs, "opened_at"),
            BankSql.instant(rs, "updated_at"));

    private static final String BATCH_COLUMNS = """
            SELECT b.id, b.participant_id, b.file_id, b.message_id, b.payment_info_id, b.business_date, b.received_at,
                   b.transaction_count, b.control_sum, b.status, b.processed_on, b.processed_at,
                   (SELECT count(*) FROM bank.transactions t WHERE t.batch_id = b.id AND t.status IN ('paid', 'returned')) AS paid,
                   (SELECT count(*) FROM bank.transactions t WHERE t.batch_id = b.id AND t.status = 'rejected') AS rejected,
                   (SELECT count(*) FROM bank.transactions t WHERE t.batch_id = b.id AND t.status = 'returned') AS returned
            FROM bank.batches b
            """;

    private static final RowMapper<Batch> BATCH = (rs, row) -> new Batch(
            rs.getObject("id", UUID.class),
            rs.getString("participant_id"),
            rs.getObject("file_id", UUID.class),
            rs.getString("message_id"),
            rs.getString("payment_info_id"),
            BankSql.date(rs, "business_date"),
            BankSql.instant(rs, "received_at"),
            rs.getInt("transaction_count"),
            rs.getLong("control_sum"),
            rs.getString("status"),
            BankSql.date(rs, "processed_on"),
            BankSql.instant(rs, "processed_at"),
            rs.getInt("paid"),
            rs.getInt("rejected"),
            rs.getInt("returned"));

    private static final String TRANSACTION_COLUMNS = """
            SELECT id, batch_id, participant_id, position, instruction_id, end_to_end_id, amount, creditor_bank, account_type,
                   account_number, creditor_name, creditor_id, status, reason, decided_on, return_due_on, return_reason,
                   returned_on
            FROM bank.transactions
            """;

    private static final RowMapper<Transaction> TRANSACTION = (rs, row) -> new Transaction(
            rs.getObject("id", UUID.class),
            rs.getObject("batch_id", UUID.class),
            rs.getString("participant_id"),
            rs.getInt("position"),
            rs.getString("instruction_id"),
            rs.getString("end_to_end_id"),
            rs.getLong("amount"),
            rs.getString("creditor_bank"),
            rs.getString("account_type"),
            rs.getString("account_number"),
            rs.getString("creditor_name"),
            rs.getString("creditor_id"),
            rs.getString("status"),
            rs.getString("reason"),
            BankSql.date(rs, "decided_on"),
            BankSql.date(rs, "return_due_on"),
            rs.getString("return_reason"),
            BankSql.date(rs, "returned_on"));

    private final JdbcClient jdbc;

    public BankRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** A bank the simulated bank pays to. */
    public record DestinationBank(String code, String name) {}

    /** The banks the simulated bank pays to, fixed and fictitious, by code. */
    public List<DestinationBank> directory() {
        return jdbc.sql("SELECT code, name FROM bank.destination_banks ORDER BY code")
                .query((rs, row) -> new DestinationBank(rs.getString("code"), rs.getString("name")))
                .list();
    }

    // The calendar.

    /** The business date, under a shared lock: a close waits for the uploads that read it, and they for a close. */
    public LocalDate businessDateShared() {
        return jdbc.sql("SELECT business_date FROM bank.calendar FOR SHARE")
                .query(LocalDate.class)
                .single();
    }

    public LocalDate lockBusinessDate() {
        return jdbc.sql("SELECT business_date FROM bank.calendar FOR UPDATE")
                .query(LocalDate.class)
                .single();
    }

    public LocalDate businessDate() {
        return jdbc.sql("SELECT business_date FROM bank.calendar")
                .query(LocalDate.class)
                .single();
    }

    public void advance(LocalDate next, Instant now) {
        jdbc.sql("UPDATE bank.calendar SET business_date = :next, closes = closes + 1, updated_at = :now")
                .param("next", next)
                .param("now", BankSql.timestamp(now))
                .update();
    }

    public void recordClose(DayClose close) {
        jdbc.sql("""
                        INSERT INTO bank.day_closes (business_date, next_date, closed_at, batches, paid, rejected, returned,
                            published)
                        VALUES (:date, :next, :closedAt, :batches, :paid, :rejected, :returned, :published)""")
                .param("date", close.businessDate())
                .param("next", close.nextDate())
                .param("closedAt", BankSql.timestamp(close.closedAt()))
                .param("batches", close.batches())
                .param("paid", close.paid())
                .param("rejected", close.rejected())
                .param("returned", close.returned())
                .param("published", close.published())
                .update();
    }

    public List<DayClose> closes(int limit) {
        return jdbc.sql("""
                        SELECT business_date, next_date, closed_at, batches, paid, rejected, returned, published
                        FROM bank.day_closes ORDER BY business_date DESC LIMIT :limit""")
                .param("limit", limit)
                .query((rs, row) -> new DayClose(
                        BankSql.date(rs, "business_date"),
                        BankSql.date(rs, "next_date"),
                        BankSql.instant(rs, "closed_at"),
                        rs.getInt("batches"),
                        rs.getInt("paid"),
                        rs.getInt("rejected"),
                        rs.getInt("returned"),
                        rs.getInt("published")))
                .list();
    }

    // Accounts and deposits.

    /** Opens the client's account the first time it is needed; its number follows from its participant. */
    public void ensureAccount(String participantId, Instant now) {
        jdbc.sql("""
                        INSERT INTO bank.accounts (participant_id, account_number, opened_at, updated_at)
                        VALUES (:participant, '7700' || :participant, :now, :now) ON CONFLICT (participant_id) DO NOTHING""")
                .param("participant", participantId)
                .param("now", BankSql.timestamp(now))
                .update();
    }

    public Optional<Account> account(String participantId) {
        return jdbc.sql(ACCOUNT_COLUMNS + "WHERE a.participant_id = :participant")
                .param("participant", participantId)
                .query(ACCOUNT)
                .optional();
    }

    public List<Account> accounts() {
        return jdbc.sql(ACCOUNT_COLUMNS + "ORDER BY a.participant_id")
                .query(ACCOUNT)
                .list();
    }

    /** Adds to the account's balance. */
    public void credit(String participantId, long amount, Instant now) {
        jdbc.sql(
                        "UPDATE bank.accounts SET balance = balance + :amount, updated_at = :now WHERE participant_id = :participant")
                .param("participant", participantId)
                .param("amount", amount)
                .param("now", BankSql.timestamp(now))
                .update();
    }

    /** Takes from the account's balance when it has that much; false when it does not (insufficient funds). */
    public boolean debit(String participantId, long amount, Instant now) {
        return jdbc.sql("""
                        UPDATE bank.accounts SET balance = balance - :amount, updated_at = :now
                        WHERE participant_id = :participant AND balance >= :amount""")
                        .param("participant", participantId)
                        .param("amount", amount)
                        .param("now", BankSql.timestamp(now))
                        .update()
                == 1;
    }

    /** The next place in the client's outbox, taken with its account's row locked until the transaction ends. */
    public long nextSequence(String participantId, Instant now) {
        return jdbc.sql("""
                        UPDATE bank.accounts SET last_sequence = last_sequence + 1, updated_at = :now
                        WHERE participant_id = :participant RETURNING last_sequence""")
                .param("participant", participantId)
                .param("now", BankSql.timestamp(now))
                .query(Long.class)
                .single();
    }

    /** Writes the deposit; false when the account has a deposit with that reference already. */
    public boolean insertDeposit(Deposit deposit) {
        return jdbc.sql("""
                        INSERT INTO bank.deposits (id, participant_id, reference, amount, business_date, deposited_at)
                        VALUES (:id, :participant, :reference, :amount, :date, :at)
                        ON CONFLICT (participant_id, reference) DO NOTHING""")
                        .param("id", deposit.id())
                        .param("participant", deposit.participantId())
                        .param("reference", deposit.reference())
                        .param("amount", deposit.amount())
                        .param("date", deposit.businessDate())
                        .param("at", BankSql.timestamp(deposit.depositedAt()))
                        .update()
                == 1;
    }

    public Optional<Deposit> deposit(String participantId, String reference) {
        return jdbc.sql("""
                        SELECT id, participant_id, reference, amount, business_date, deposited_at FROM bank.deposits
                        WHERE participant_id = :participant AND reference = :reference""")
                .param("participant", participantId)
                .param("reference", reference)
                .query((rs, row) -> new Deposit(
                        rs.getObject("id", UUID.class),
                        rs.getString("participant_id"),
                        rs.getString("reference"),
                        rs.getLong("amount"),
                        BankSql.date(rs, "business_date"),
                        BankSql.instant(rs, "deposited_at")))
                .optional();
    }

    public List<Deposit> deposits(String participantId, int limit) {
        return jdbc.sql("""
                        SELECT id, participant_id, reference, amount, business_date, deposited_at FROM bank.deposits
                        WHERE (CAST(:participant AS text) IS NULL OR participant_id = :participant)
                        ORDER BY deposited_at DESC, id DESC LIMIT :limit""")
                .param("participant", participantId, Types.VARCHAR)
                .param("limit", limit)
                .query((rs, row) -> new Deposit(
                        rs.getObject("id", UUID.class),
                        rs.getString("participant_id"),
                        rs.getString("reference"),
                        rs.getLong("amount"),
                        BankSql.date(rs, "business_date"),
                        BankSql.instant(rs, "deposited_at")))
                .list();
    }

    // Files.

    public void insertFile(
            UUID id,
            String participantId,
            String direction,
            String fileType,
            String messageId,
            byte[] sha256,
            byte[] content,
            LocalDate businessDate,
            Instant createdAt,
            UUID batchId,
            Long sequence,
            LocalDate publishOn,
            boolean withheld,
            List<String> faults) {
        jdbc.sql("""
                        INSERT INTO bank.files (id, participant_id, direction, file_type, message_id, sha256, content,
                            business_date, created_at, batch_id, sequence, published_at, publish_on, withheld, faults)
                        VALUES (:id, :participant, :direction, :type, :messageId, :sha256, :content, :date, :createdAt, :batchId,
                            :sequence, :publishedAt, :publishOn, :withheld, CAST(:faults AS text[]))""")
                .param("id", id)
                .param("participant", participantId)
                .param("direction", direction)
                .param("type", fileType)
                .param("messageId", messageId)
                .param("sha256", sha256)
                .param("content", content)
                .param("date", businessDate)
                .param("createdAt", BankSql.timestamp(createdAt))
                .param("batchId", batchId, Types.OTHER)
                .param("sequence", sequence, Types.BIGINT)
                .param(
                        "publishedAt",
                        sequence == null ? null : BankSql.timestamp(createdAt),
                        Types.TIMESTAMP_WITH_TIMEZONE)
                .param("publishOn", publishOn, Types.DATE)
                .param("withheld", withheld)
                .param("faults", BankSql.array(faults))
                .update();
    }

    /** Puts a file that waited into the outbox, at the given place. */
    public void publish(UUID fileId, long sequence, Instant now) {
        jdbc.sql("UPDATE bank.files SET sequence = :sequence, published_at = :now WHERE id = :id AND sequence IS NULL")
                .param("id", fileId)
                .param("sequence", sequence)
                .param("now", BankSql.timestamp(now))
                .update();
    }

    public Optional<File> receivedFile(String participantId, String messageId) {
        return jdbc.sql(FILE_COLUMNS
                        + "WHERE participant_id = :participant AND message_id = :messageId AND direction = 'received'")
                .param("participant", participantId)
                .param("messageId", messageId)
                .query(FILE)
                .optional();
    }

    public Optional<File> file(UUID fileId) {
        return jdbc.sql(FILE_COLUMNS + "WHERE id = :id")
                .param("id", fileId)
                .query(FILE)
                .optional();
    }

    public Optional<byte[]> content(UUID fileId) {
        return jdbc.sql("SELECT content FROM bank.files WHERE id = :id")
                .param("id", fileId)
                .query((rs, row) -> rs.getBytes("content"))
                .optional();
    }

    /** The client's outbox after a place, in order. */
    public List<File> outbox(String participantId, long after, int limit) {
        return jdbc.sql(FILE_COLUMNS + """
                        WHERE participant_id = :participant AND sequence > :after ORDER BY sequence LIMIT :limit""")
                .param("participant", participantId)
                .param("after", after)
                .param("limit", limit)
                .query(FILE)
                .list();
    }

    /** Every file, newest first, of one client or of all. */
    public List<File> files(String participantId, int limit) {
        return jdbc.sql(FILE_COLUMNS + """
                        WHERE (CAST(:participant AS text) IS NULL OR participant_id = :participant)
                        ORDER BY created_at DESC, id DESC LIMIT :limit""")
                .param("participant", participantId, Types.VARCHAR)
                .param("limit", limit)
                .query(FILE)
                .list();
    }

    /** The reports of a batch, oldest first. */
    public List<File> reportsOf(UUID batchId) {
        return jdbc.sql(FILE_COLUMNS + "WHERE batch_id = :batchId AND direction = 'published' ORDER BY created_at, id")
                .param("batchId", batchId)
                .query(FILE)
                .list();
    }

    /** Reports that wait for a close at or before this date to be published, oldest first. */
    public List<File> lateDue(LocalDate date) {
        return jdbc.sql(FILE_COLUMNS + """
                        WHERE sequence IS NULL AND publish_on IS NOT NULL AND publish_on <= :date AND NOT withheld
                        ORDER BY created_at, id""").param("date", date).query(FILE).list();
    }

    // Batches and transactions.

    public void insertBatch(
            UUID id,
            String participantId,
            UUID fileId,
            String messageId,
            String paymentInfoId,
            LocalDate date,
            Instant receivedAt,
            int count,
            long sum) {
        jdbc.sql("""
                        INSERT INTO bank.batches (id, participant_id, file_id, message_id, payment_info_id, business_date,
                            received_at, transaction_count, control_sum, status)
                        VALUES (:id, :participant, :fileId, :messageId, :paymentInfoId, :date, :receivedAt, :count, :sum,
                            'received')""")
                .param("id", id)
                .param("participant", participantId)
                .param("fileId", fileId)
                .param("messageId", messageId)
                .param("paymentInfoId", paymentInfoId)
                .param("date", date)
                .param("receivedAt", BankSql.timestamp(receivedAt))
                .param("count", count)
                .param("sum", sum)
                .update();
    }

    public void insertTransaction(UUID id, UUID batchId, String participantId, BankMessages.Transaction transaction) {
        jdbc.sql("""
                        INSERT INTO bank.transactions (id, batch_id, participant_id, position, instruction_id, end_to_end_id,
                            amount, currency, creditor_bank, account_type, account_number, creditor_name, creditor_id, status)
                        VALUES (:id, :batchId, :participant, :position, :instructionId, :endToEndId, :amount, :currency, :bank,
                            :accountType, :accountNumber, :name, :creditorId, 'pending')""")
                .param("id", id)
                .param("batchId", batchId)
                .param("participant", participantId)
                .param("position", transaction.position())
                .param("instructionId", transaction.instructionId(), Types.VARCHAR)
                .param("endToEndId", transaction.endToEndId())
                .param("amount", transaction.amount())
                .param("currency", transaction.currency())
                .param("bank", transaction.bankCode())
                .param("accountType", transaction.accountType(), Types.VARCHAR)
                .param("accountNumber", transaction.accountNumber())
                .param("name", transaction.creditorName())
                .param("creditorId", transaction.creditorId(), Types.VARCHAR)
                .update();
    }

    public Optional<Batch> batch(String participantId, String messageId) {
        return jdbc.sql(BATCH_COLUMNS + "WHERE b.participant_id = :participant AND b.message_id = :messageId")
                .param("participant", participantId)
                .param("messageId", messageId)
                .query(BATCH)
                .optional();
    }

    public Optional<Batch> batch(UUID batchId) {
        return jdbc.sql(BATCH_COLUMNS + "WHERE b.id = :id")
                .param("id", batchId)
                .query(BATCH)
                .optional();
    }

    public List<Batch> batches(String participantId, int limit) {
        return jdbc.sql(BATCH_COLUMNS + """
                        WHERE (CAST(:participant AS text) IS NULL OR b.participant_id = :participant)
                        ORDER BY b.received_at DESC, b.id DESC LIMIT :limit""")
                .param("participant", participantId, Types.VARCHAR)
                .param("limit", limit)
                .query(BATCH)
                .list();
    }

    /** The batches received up to this business date and not decided, in order of arrival, locked. */
    public List<Batch> lockPending(LocalDate date) {
        List<UUID> ids = jdbc.sql("""
                        SELECT id FROM bank.batches WHERE status = 'received' AND business_date <= :date
                        ORDER BY received_at, id FOR UPDATE""").param("date", date).query(UUID.class).list();
        return ids.stream().map(id -> batch(id).orElseThrow()).toList();
    }

    public void processed(UUID batchId, LocalDate date, Instant now) {
        jdbc.sql("""
                        UPDATE bank.batches SET status = 'processed', processed_on = :date, processed_at = :now
                        WHERE id = :id AND status = 'received'""")
                .param("id", batchId)
                .param("date", date)
                .param("now", BankSql.timestamp(now))
                .update();
    }

    public List<Transaction> transactionsOf(UUID batchId) {
        return jdbc.sql(TRANSACTION_COLUMNS + "WHERE batch_id = :batchId ORDER BY position")
                .param("batchId", batchId)
                .query(TRANSACTION)
                .list();
    }

    public void paid(UUID transactionId, LocalDate date, LocalDate returnDueOn, String returnReason) {
        jdbc.sql("""
                        UPDATE bank.transactions SET status = 'paid', decided_on = :date, return_due_on = :due,
                            return_reason = :reason
                        WHERE id = :id AND status = 'pending'""")
                .param("id", transactionId)
                .param("date", date)
                .param("due", returnDueOn, Types.DATE)
                .param("reason", returnReason, Types.VARCHAR)
                .update();
    }

    public void rejected(UUID transactionId, LocalDate date, String reason) {
        jdbc.sql("""
                        UPDATE bank.transactions SET status = 'rejected', decided_on = :date, reason = :reason
                        WHERE id = :id AND status = 'pending'""")
                .param("id", transactionId)
                .param("date", date)
                .param("reason", reason)
                .update();
    }

    /** Paid transactions due to come back at a close of this date or before, in order of their batches, locked. */
    public List<Transaction> lockReturnsDue(LocalDate date) {
        return jdbc.sql("""
                        SELECT t.id, t.batch_id, t.participant_id, t.position, t.instruction_id, t.end_to_end_id, t.amount,
                               t.creditor_bank, t.account_type, t.account_number, t.creditor_name, t.creditor_id, t.status,
                               t.reason, t.decided_on, t.return_due_on, t.return_reason, t.returned_on
                        FROM bank.transactions t JOIN bank.batches b ON b.id = t.batch_id
                        WHERE t.status = 'paid' AND t.return_due_on <= :date
                        ORDER BY t.participant_id, b.received_at, b.id, t.position FOR UPDATE OF t""").param("date", date).query(TRANSACTION).list();
    }

    public void returned(UUID transactionId, LocalDate date) {
        jdbc.sql(
                        "UPDATE bank.transactions SET status = 'returned', returned_on = :date WHERE id = :id AND status = 'paid'")
                .param("id", transactionId)
                .param("date", date)
                .update();
    }

    // Faults.

    /** A fault switch: off, for the next batch, or on until switched off. */
    public record Fault(String kind, String mode, Instant updatedAt) {}

    public List<Fault> faults() {
        return jdbc.sql("SELECT kind, mode, updated_at FROM bank.faults ORDER BY kind")
                .query((rs, row) ->
                        new Fault(rs.getString("kind"), rs.getString("mode"), BankSql.instant(rs, "updated_at")))
                .list();
    }

    public void setFault(String kind, String mode, Instant now) {
        jdbc.sql("UPDATE bank.faults SET mode = :mode, updated_at = :now WHERE kind = :kind")
                .param("kind", kind)
                .param("mode", mode)
                .param("now", BankSql.timestamp(now))
                .update();
    }

    /**
     * Takes the faults switched on for one batch, inside the caller's transaction: a fault set for the next batch is
     * switched off as it is taken, so only one batch gets it.
     */
    public List<String> takeFaults(Instant now) {
        List<Fault> on = jdbc.sql(
                        "SELECT kind, mode, updated_at FROM bank.faults WHERE mode <> 'off' ORDER BY kind FOR UPDATE")
                .query((rs, row) ->
                        new Fault(rs.getString("kind"), rs.getString("mode"), BankSql.instant(rs, "updated_at")))
                .list();
        for (Fault fault : on) {
            if ("next".equals(fault.mode())) {
                setFault(fault.kind(), "off", now);
            }
        }
        return on.stream().map(Fault::kind).toList();
    }
}
