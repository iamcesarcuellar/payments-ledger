package com.iamcesarcuellar.ledger.tests.guarantees;

import java.util.List;

/**
 * The guarantees of the simulator's bank schema: the business date, the clients' accounts and deposits, the files
 * received and published, the batches with their transactions, the day closes and the faults.
 */
final class BankCases {

    private static final String ACCOUNT = "participant_id = '800001'";
    private static final String DEPOSIT = "id = '019b0000-0000-7000-8000-000000000061'";
    private static final String RECEIVED_FILE = "id = '019b0000-0000-7000-8000-000000000071'";
    private static final String PUBLISHED_FILE_ID = "'019b0000-0000-7000-8000-000000000072'";
    private static final String PUBLISHED_FILE = "id = " + PUBLISHED_FILE_ID;
    private static final String WITHHELD_FILE_ID = "'019b0000-0000-7000-8000-0000000000f7'";
    private static final String WITHHELD_FILE = "id = " + WITHHELD_FILE_ID;
    private static final String BATCH = "id = '019b0000-0000-7000-8000-000000000081'";
    private static final String SPARE_BATCH_ID = "'019b0000-0000-7000-8000-0000000000f8'";
    private static final String SPARE_BATCH = "id = " + SPARE_BATCH_ID;
    private static final String RECEIVED_BATCH_ID = "'019b0000-0000-7000-8000-0000000000f9'";
    private static final String RECEIVED_BATCH = "id = " + RECEIVED_BATCH_ID;
    private static final String PAID = "id = '019b0000-0000-7000-8000-000000000091'";
    private static final String REJECTED = "id = '019b0000-0000-7000-8000-000000000092'";
    private static final String RETURNED = "id = '019b0000-0000-7000-8000-000000000093'";
    private static final String PENDING_ID = "'019b0000-0000-7000-8000-0000000000fa'";
    private static final String PENDING = "id = " + PENDING_ID;

    private BankCases() {}

    static List<Case> cases() {
        return List.of(
                Case.violates("bank.calendar.calendar_one_row", "a second calendar")
                        .copy("bank.calendar", "true", "id", "false"),
                Case.violates("bank.calendar.calendar_weekday", "a business date on a Saturday")
                        .update("bank.calendar", "true", "business_date = DATE '2026-11-28'"),
                Case.violates("bank.calendar.calendar_weekday", "a business date on a Sunday")
                        .update("bank.calendar", "true", "business_date = DATE '2026-11-29'"),
                Case.accepts("bank.calendar.calendar_weekday", "a Friday and a Monday")
                        .update("bank.calendar", "true", "business_date = DATE '2026-11-27'")
                        .update("bank.calendar", "true", "business_date = DATE '2026-11-30'"),
                Case.violates("bank.day_closes.day_closes_counts", "a negative count of batches")
                        .update("bank.day_closes", "true", "batches = -1"),
                Case.violates("bank.day_closes.day_closes_in_order", "a next date that is the day closed")
                        .update("bank.day_closes", "true", "next_date = business_date"),
                Case.violates("bank.day_closes.day_closes_keep", "a close changed")
                        .update("bank.day_closes", "true", "published = published + 1")
                        .state("23001"),
                Case.violates("bank.day_closes.day_closes_keep", "a close deleted")
                        .delete("bank.day_closes", "true")
                        .state("23001"),
                Case.violates("bank.destination_banks.destination_banks_code_format", "a code of three digits")
                        .copy("bank.destination_banks", "code = '9001'", "code", "'901'"),
                Case.violates("bank.faults.faults_kind_known", "an unknown fault")
                        .copy("bank.faults", "kind = 'late_report'", "kind", "'slow_report'"),
                Case.violates("bank.faults.faults_mode_known", "an unknown mode")
                        .update("bank.faults", "kind = 'late_report'", "mode = 'always'"),
                Case.violates("bank.accounts.accounts_balance_never_negative", "a balance below zero")
                        .update("bank.accounts", ACCOUNT, "balance = -1"),
                Case.violates("bank.accounts.accounts_balance_never_negative", "a balance over the limit")
                        .update("bank.accounts", ACCOUNT, "balance = 9007199254740992"),
                Case.accepts("bank.accounts.accounts_balance_never_negative", "a balance of zero and one at the limit")
                        .update("bank.accounts", ACCOUNT, "balance = 0, updated_at = now()")
                        .update("bank.accounts", ACCOUNT, "balance = 9007199254740991, updated_at = now()"),
                Case.violates("bank.accounts.accounts_currency", "an account in dollars")
                        .update("bank.accounts", ACCOUNT, "currency = 'USD'"),
                Case.violates("bank.accounts.accounts_number_format", "a number of nine digits")
                        .update("bank.accounts", ACCOUNT, "account_number = '800001000'"),
                Case.violates("bank.accounts.accounts_sequence", "a negative sequence")
                        .update("bank.accounts", ACCOUNT, "last_sequence = -1"),
                Case.violates("bank.accounts.accounts_number_unique", "two accounts with one number")
                        .copy("bank.accounts", ACCOUNT, "participant_id", "'900001'"),
                Case.violates("bank.accounts.accounts_keep", "an account's opening changed")
                        .update("bank.accounts", ACCOUNT, "opened_at = opened_at - interval '1 day'")
                        .state("23001"),
                Case.violates("bank.accounts.accounts_keep", "an account nothing names deleted")
                        .copy("bank.accounts", ACCOUNT, "participant_id", "'900001'", "account_number", "'9000010001'")
                        .delete("bank.accounts", "participant_id = '900001'")
                        .state("23001"),
                Case.accepts("bank.accounts.accounts_keep", "a payout paid from the account")
                        .update(
                                "bank.accounts",
                                ACCOUNT,
                                "balance = balance - 100000, last_sequence = last_sequence + 1, updated_at = now()"),
                Case.violates("bank.deposits.deposits_amount_range", "a deposit of zero pesos")
                        .update("bank.deposits", DEPOSIT, "amount = 0"),
                Case.accepts("bank.deposits.deposits_amount_range", "the largest amount, as a new deposit")
                        .copy(
                                "bank.deposits",
                                DEPOSIT,
                                "id",
                                "uuidv7()",
                                "reference",
                                "'DEP-FIXTURE-2'",
                                "amount",
                                "999999999999999"),
                Case.violates("bank.deposits.deposits_reference_length", "an empty reference")
                        .update("bank.deposits", DEPOSIT, "reference = ''"),
                Case.violates("bank.deposits.deposits_reference_length", "a reference with spaces around it")
                        .update("bank.deposits", DEPOSIT, "reference = ' ' || reference"),
                Case.violates("bank.deposits.deposits_reference_length", "a reference of 65 characters")
                        .update("bank.deposits", DEPOSIT, "reference = repeat('r', 65)"),
                Case.accepts("bank.deposits.deposits_reference_length", "a reference of 64 characters")
                        .copy("bank.deposits", DEPOSIT, "id", "uuidv7()", "reference", "repeat('r', 64)"),
                Case.violates("bank.deposits.deposits_reference_unique", "one reference twice")
                        .copy("bank.deposits", DEPOSIT, "id", "uuidv7()"),
                Case.violates("bank.deposits.deposits_keep", "a deposit's amount changed")
                        .update("bank.deposits", DEPOSIT, "amount = amount + 1")
                        .state("23001"),
                Case.violates("bank.deposits.deposits_keep", "a deposit deleted")
                        .delete("bank.deposits", DEPOSIT)
                        .state("23001"),
                Case.violates("bank.files.files_direction_known", "an unknown direction")
                        .update("bank.files", PUBLISHED_FILE, "direction = 'sent'"),
                Case.violates("bank.files.files_fingerprint", "a fingerprint of other content")
                        .update("bank.files", PUBLISHED_FILE, "content = convert_to('<Other/>', 'UTF8')"),
                Case.violates("bank.files.files_publication", "a sequence with no publication")
                        .update("bank.files", PUBLISHED_FILE, "published_at = NULL"),
                Case.violates("bank.files.files_received_shape", "a received batch withheld")
                        .update("bank.files", RECEIVED_FILE, "withheld = true"),
                Case.violates("bank.files.files_received_shape", "a received batch in the outbox")
                        .update("bank.files", RECEIVED_FILE, "sequence = 2, published_at = now()"),
                Case.violates("bank.files.files_sequence_positive", "a file numbered zero")
                        .update("bank.files", PUBLISHED_FILE, "sequence = 0"),
                Case.violates("bank.files.files_type_direction", "a batch file published")
                        .update("bank.files", PUBLISHED_FILE, "file_type = 'pain.001.001.09'"),
                Case.violates("bank.files.files_type_known", "an unknown file type")
                        .update("bank.files", PUBLISHED_FILE, "file_type = 'camt.053.001.08'"),
                Case.violates("bank.files.files_received_once", "one batch received twice")
                        .copy("bank.files", RECEIVED_FILE, "id", "uuidv7()"),
                Case.accepts("bank.files.files_received_once", "one report published twice")
                        .copy("bank.files", PUBLISHED_FILE, "id", "uuidv7()", "sequence", "2"),
                Case.violates("bank.files.files_outbox", "two files with one sequence")
                        .copy("bank.files", PUBLISHED_FILE, "id", "uuidv7()"),
                Case.violates("bank.files.files_keep", "a file's message changed")
                        .update("bank.files", RECEIVED_FILE, "message_id = 'OTHER'")
                        .state("23001"),
                Case.violates("bank.files.files_keep", "a file deleted")
                        .delete("bank.files", PUBLISHED_FILE)
                        .state("23001"),
                Case.accepts("bank.files.files_keep", "a withheld report published")
                        .copy(
                                "bank.files",
                                PUBLISHED_FILE,
                                "id",
                                WITHHELD_FILE_ID,
                                "sequence",
                                "NULL",
                                "published_at",
                                "NULL",
                                "withheld",
                                "true")
                        .update("bank.files", WITHHELD_FILE, "sequence = 2, published_at = now(), withheld = false"),
                Case.violates("bank.batches.batches_counts", "a batch of no transactions")
                        .update("bank.batches", BATCH, "transaction_count = 0"),
                Case.violates("bank.batches.batches_processed", "processed with no date")
                        .update("bank.batches", BATCH, "processed_on = NULL"),
                Case.violates("bank.batches.batches_processed", "processed before the day it arrived")
                        .update("bank.batches", BATCH, "processed_on = business_date - 1"),
                Case.violates("bank.batches.batches_processed", "received with a processing date only")
                        .update("bank.batches", BATCH, "status = 'received', processed_at = NULL"),
                Case.violates("bank.batches.batches_processed", "received with a processing instant only")
                        .update("bank.batches", BATCH, "status = 'received', processed_on = NULL"),
                Case.violates("bank.batches.batches_status_known", "an unknown status")
                        .update(
                                "bank.batches",
                                BATCH,
                                "status = 'cancelled', processed_on = NULL, processed_at = NULL"),
                Case.violates("bank.batches.batches_file_unique", "two batches of one file")
                        .copy("bank.batches", BATCH, "id", "uuidv7()", "message_id", "'BATCHFIXTURE0002'"),
                Case.violates("bank.batches.batches_message_unique", "two batches with one message")
                        .copy("bank.batches", BATCH, "id", "uuidv7()", "file_id", PUBLISHED_FILE_ID),
                Case.violates("bank.batches.batches_keep", "a batch's sum changed")
                        .update("bank.batches", BATCH, "control_sum = control_sum + 1")
                        .state("23001"),
                Case.violates("bank.batches.batches_keep", "a batch nothing names deleted")
                        .copy(
                                "bank.batches",
                                BATCH,
                                "id",
                                SPARE_BATCH_ID,
                                "file_id",
                                PUBLISHED_FILE_ID,
                                "message_id",
                                "'BATCHFIXTURE0002'")
                        .delete("bank.batches", SPARE_BATCH)
                        .state("23001"),
                Case.accepts("bank.batches.batches_keep", "a received batch processed")
                        .copy(
                                "bank.batches",
                                BATCH,
                                "id",
                                RECEIVED_BATCH_ID,
                                "file_id",
                                PUBLISHED_FILE_ID,
                                "message_id",
                                "'BATCHFIXTURE0003'",
                                "status",
                                "'received'",
                                "processed_on",
                                "NULL",
                                "processed_at",
                                "NULL")
                        .update(
                                "bank.batches",
                                RECEIVED_BATCH,
                                "status = 'processed', processed_on = business_date, processed_at = now()"),
                Case.violates("bank.transactions.transactions_amount_range", "a transaction of zero pesos")
                        .update("bank.transactions", PAID, "amount = 0"),
                Case.accepts("bank.transactions.transactions_amount_range", "the largest amount, as a new transaction")
                        .copy(
                                "bank.transactions",
                                PAID,
                                "id",
                                "uuidv7()",
                                "position",
                                "4",
                                "end_to_end_id",
                                "'E2EBANK4'",
                                "status",
                                "'pending'",
                                "decided_on",
                                "NULL",
                                "amount",
                                "999999999999999"),
                Case.violates("bank.transactions.transactions_currency", "a transaction in dollars")
                        .update("bank.transactions", PAID, "currency = 'USD'"),
                Case.violates("bank.transactions.transactions_decided", "paid with no date of decision")
                        .update("bank.transactions", PAID, "decided_on = NULL"),
                Case.violates("bank.transactions.transactions_reason_known", "an unknown reason")
                        .update("bank.transactions", REJECTED, "reason = 'XX01'"),
                Case.violates("bank.transactions.transactions_rejected", "a rejection with no reason")
                        .update("bank.transactions", REJECTED, "reason = NULL"),
                Case.violates("bank.transactions.transactions_rejected", "a paid transaction with a reason")
                        .update("bank.transactions", PAID, "reason = 'AC01'"),
                Case.violates("bank.transactions.transactions_return_due", "a return due with no reason")
                        .update("bank.transactions", PAID, "return_due_on = DATE '2026-11-27'"),
                Case.violates("bank.transactions.transactions_return_due", "a return due the day it was decided")
                        .update("bank.transactions", RETURNED, "return_due_on = decided_on"),
                Case.violates("bank.transactions.transactions_return_due", "a rejection due to come back")
                        .update(
                                "bank.transactions",
                                REJECTED,
                                "return_due_on = DATE '2026-11-27', return_reason = 'AC04'"),
                Case.violates("bank.transactions.transactions_return_reason_known", "an unknown reason of return")
                        .update("bank.transactions", RETURNED, "return_reason = 'AC01'"),
                Case.violates("bank.transactions.transactions_returned", "returned with no date")
                        .update("bank.transactions", RETURNED, "returned_on = NULL"),
                Case.violates("bank.transactions.transactions_returned", "paid with a date of return")
                        .update("bank.transactions", PAID, "returned_on = DATE '2026-11-27'"),
                Case.violates("bank.transactions.transactions_status_known", "an unknown status")
                        .update("bank.transactions", PAID, "status = 'lost'"),
                Case.violates("bank.transactions.transactions_position_unique", "two transactions in one position")
                        .copy("bank.transactions", PAID, "id", "uuidv7()", "end_to_end_id", "'E2EBANK4'"),
                Case.violates("bank.transactions.transactions_end_to_end_unique", "one end-to-end id twice in a batch")
                        .copy("bank.transactions", PAID, "id", "uuidv7()", "position", "4"),
                Case.violates("bank.transactions.transactions_decided_once", "a transaction that arrives paid")
                        .copy(
                                "bank.transactions",
                                PAID,
                                "id",
                                "uuidv7()",
                                "position",
                                "4",
                                "end_to_end_id",
                                "'E2EBANK4'")
                        .state("23514")
                        .saying("arrives pending"),
                Case.violates("bank.transactions.transactions_decided_once", "a rejected transaction paid")
                        .update("bank.transactions", REJECTED, "status = 'paid', reason = NULL")
                        .state("23001")
                        .saying("cannot become"),
                Case.violates("bank.transactions.transactions_decided_once", "a returned transaction paid again")
                        .update("bank.transactions", RETURNED, "status = 'paid', returned_on = NULL")
                        .state("23001")
                        .saying("cannot become"),
                Case.violates("bank.transactions.transactions_decided_once", "a return due set as it is returned")
                        .update(
                                "bank.transactions",
                                PAID,
                                "status = 'returned', returned_on = DATE '2026-11-27', "
                                        + "return_due_on = DATE '2026-11-27', return_reason = 'AC04'")
                        .state("23001")
                        .saying("keeps what its decision set"),
                Case.accepts("bank.transactions.transactions_decided_once", "a pending transaction paid and returned")
                        .copy(
                                "bank.transactions",
                                PAID,
                                "id",
                                PENDING_ID,
                                "position",
                                "4",
                                "end_to_end_id",
                                "'E2EBANK4'",
                                "status",
                                "'pending'",
                                "decided_on",
                                "NULL")
                        .update(
                                "bank.transactions",
                                PENDING,
                                "status = 'paid', decided_on = DATE '2026-11-26', "
                                        + "return_due_on = DATE '2026-11-27', return_reason = 'MS03'")
                        .update("bank.transactions", PENDING, "status = 'returned', returned_on = DATE '2026-11-27'"),
                Case.violates("bank.transactions.transactions_keep", "a transaction deleted")
                        .delete("bank.transactions", REJECTED)
                        .state("23001"),
                Case.violates("bank.transactions.transactions_keep", "a payee changed as it is paid")
                        .copy(
                                "bank.transactions",
                                PAID,
                                "id",
                                PENDING_ID,
                                "position",
                                "4",
                                "end_to_end_id",
                                "'E2EBANK4'",
                                "status",
                                "'pending'",
                                "decided_on",
                                "NULL")
                        .update(
                                "bank.transactions",
                                PENDING,
                                "status = 'paid', decided_on = DATE '2026-11-26', creditor_name = 'Someone else'")
                        .state("23001"));
    }
}
