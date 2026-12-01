package com.iamcesarcuellar.ledger.tests.guarantees;

import java.util.List;

/** The guarantees of the payouts schema: destinations, batches, payouts and the bank's files and answers. */
final class PayoutsCases {

    private static final String PAID = "id = ${paidPayout}";
    private static final String REJECTED = "id = ${rejectedPayout}";
    private static final String RETURNED = "id = ${returnedPayout}";
    private static final String CANCELLED = "id = ${cancelledPayout}";
    private static final String BATCH = "id = ${batch}";
    private static final String COPIED_BATCH = "organization_id = ${org} AND number = 1001";
    private static final String DESTINATION = "id = ${destination}";
    private static final String INACTIVE = "organization_id = ${org} AND status = 'inactive'";
    private static final String FILE = "organization_id = ${org} AND sequence = 1";
    private static final String COPIED_FILE = "organization_id = ${org} AND sequence = 99";
    private static final String ANSWER =
            "file_id = (SELECT id FROM payouts.bank_files WHERE " + FILE + ") AND position = 1";
    private static final String WAITING = "payout_id = ${waitedPayout}";
    private static final String OWN = "organization_id = ${org}";
    private static final String REQUEST_ENTRY =
            "id = (SELECT request_entry_id FROM payouts.payouts WHERE " + CANCELLED + ")";
    private static final String CANCELLATION_ENTRY =
            "id = (SELECT cancellation_entry_id FROM payouts.payouts WHERE " + CANCELLED + ")";
    private static final String RETURN_ENTRY =
            "id = (SELECT return_entry_id FROM payouts.payouts WHERE " + RETURNED + ")";
    private static final String VERSION_4 = "'6f1c2a3b-4d5e-4f60-8a7b-9c0d1e2f3a4b'";
    private static final String NEW_PAYOUT = "'019b0000-0000-7000-8000-0000000b0001'";
    private static final String OTHER_PAYOUT = "'019b0000-0000-7000-8000-0000000b0002'";
    private static final String NEW_REQUEST =
            "(SELECT id FROM ledger.entries WHERE origin_id = " + NEW_PAYOUT + " AND kind = 'payout_request')";
    private static final String OTHER_REQUEST =
            "(SELECT id FROM ledger.entries WHERE origin_id = " + OTHER_PAYOUT + " AND kind = 'payout_request')";
    private static final String NEW_CANCELLATION =
            "(SELECT id FROM ledger.entries WHERE origin_id = " + NEW_PAYOUT + " AND kind = 'payout_cancellation')";
    private static final String NEW_DESTINATION = "'019b0000-0000-7000-8000-0000000d0001'";
    private static final String OTHER_WALLET =
            "(SELECT id FROM accounts.wallets WHERE organization_id = ${org} " + "AND id <> wallet_id LIMIT 1)";
    private static final String OTHER_ORGANIZATION =
            "(SELECT id FROM identity.organizations WHERE id <> ${org} " + "LIMIT 1)";

    private PayoutsCases() {}

    static List<Case> cases() {
        return List.of(
                Case.violates("payouts.destinations.destinations_account_number_format", "an account of 5 digits")
                        .update("payouts.destinations", DESTINATION, "account_number = '12345'"),
                Case.violates("payouts.destinations.destinations_account_number_format", "an account of 21 digits")
                        .update("payouts.destinations", DESTINATION, "account_number = repeat('1', 21)"),
                Case.violates("payouts.destinations.destinations_account_number_format", "an account with letters")
                        .update("payouts.destinations", DESTINATION, "account_number = '12345A7890'"),
                Case.accepts(
                                "payouts.destinations.destinations_account_number_format",
                                "accounts of 6 and 20 digits, as new destinations")
                        .copy(
                                "payouts.destinations",
                                DESTINATION,
                                "id",
                                "pg_temp.id_like(id)",
                                "account_number",
                                "'123456'")
                        .copy(
                                "payouts.destinations",
                                DESTINATION,
                                "id",
                                "pg_temp.id_like(id)",
                                "account_number",
                                "repeat('2', 20)"),
                Case.violates("payouts.destinations.destinations_account_type_known", "an unknown kind of account")
                        .update("payouts.destinations", DESTINATION, "account_type = 'current'"),
                Case.violates("payouts.destinations.destinations_bank_code_format", "a bank code of 3 digits")
                        .update("payouts.destinations", DESTINATION, "bank_code = '901'"),
                Case.violates("payouts.destinations.destinations_bank_name_length", "an empty bank name")
                        .update("payouts.destinations", DESTINATION, "bank_name = ''"),
                Case.violates("payouts.destinations.destinations_bank_name_length", "a bank name of 141 characters")
                        .update("payouts.destinations", DESTINATION, "bank_name = repeat('b', 141)"),
                Case.violates("payouts.destinations.destinations_created_at_is_id_time", "a creation not the id's")
                        .update("payouts.destinations", DESTINATION, "created_at = created_at + interval '1 second'"),
                Case.violates("payouts.destinations.destinations_created_at_is_id_time", "an id of version 4")
                        .copy("payouts.destinations", DESTINATION, "id", VERSION_4),
                Case.violates("payouts.destinations.destinations_deactivated", "inactive with no instant of it")
                        .update("payouts.destinations", DESTINATION, "status = 'inactive'"),
                Case.violates("payouts.destinations.destinations_deactivated", "deactivated before it was added")
                        .update("payouts.destinations", INACTIVE, "deactivated_at = created_at - interval '1 second'"),
                Case.violates("payouts.destinations.destinations_deactivated", "active with an instant of deactivation")
                        .update(
                                "payouts.destinations",
                                DESTINATION,
                                "deactivated_at = created_at + interval '1 second'"),
                Case.violates("payouts.destinations.destinations_deactivated", "active with who deactivated it")
                        .update("payouts.destinations", DESTINATION, "deactivated_by = created_by"),
                Case.violates("payouts.destinations.destinations_document_number_format", "a NIT with no check digit")
                        .update("payouts.destinations", DESTINATION, "holder_document_number = '999000222'"),
                Case.violates("payouts.destinations.destinations_document_type_known", "an unknown document type")
                        .without("payouts.destinations", "destinations_document_number_format")
                        .update("payouts.destinations", DESTINATION, "holder_document_type = 'xx'"),
                Case.violates("payouts.destinations.destinations_holder_name_length", "an empty holder name")
                        .update("payouts.destinations", DESTINATION, "holder_name = ''"),
                Case.violates("payouts.destinations.destinations_holder_name_length", "a name of 121 characters")
                        .update("payouts.destinations", DESTINATION, "holder_name = repeat('h', 121)"),
                Case.violates("payouts.destinations.destinations_status_known", "an unknown status")
                        .update("payouts.destinations", DESTINATION, "status = 'bogus'"),
                Case.violates("payouts.destinations.destinations_payout_key", "the key a payout names, twice")
                        .without("payouts.destinations", "destinations_pkey")
                        .copy("payouts.destinations", DESTINATION, "account_number", "'1234567891'"),
                Case.violates("payouts.destinations.destinations_one_active", "one bank account active twice")
                        .copy("payouts.destinations", DESTINATION, "id", "pg_temp.id_like(id)"),
                Case.accepts("payouts.destinations.destinations_one_active", "a deactivated account, added again")
                        .copy(
                                "payouts.destinations",
                                INACTIVE,
                                "id",
                                "pg_temp.id_like(id)",
                                "status",
                                "'active'",
                                "deactivated_at",
                                "NULL",
                                "deactivated_by",
                                "NULL"),
                Case.violates("payouts.destinations.destinations_wallet_fk", "a destination of no wallet")
                        .copy(
                                "payouts.destinations",
                                DESTINATION,
                                "id",
                                "pg_temp.id_like(id)",
                                "wallet_id",
                                "uuidv7()"),
                Case.violates("payouts.destinations.destinations_deactivated_once", "an inactive destination reopened")
                        .update(
                                "payouts.destinations",
                                INACTIVE,
                                "status = 'active', deactivated_at = NULL, " + "deactivated_by = NULL")
                        .state("23001"),
                Case.violates("payouts.destinations.destinations_deactivated_once", "a destination deactivated twice")
                        .update(
                                "payouts.destinations",
                                INACTIVE,
                                "deactivated_at = deactivated_at + interval '1 second'")
                        .state("23001"),
                Case.accepts("payouts.destinations.destinations_deactivated_once", "an active destination deactivated")
                        .update(
                                "payouts.destinations",
                                DESTINATION,
                                "status = 'inactive', "
                                        + "deactivated_at = created_at + interval '1 second', deactivated_by = created_by"),
                Case.violates("payouts.destinations.destinations_keep", "a holder's name changed as it is deactivated")
                        .update(
                                "payouts.destinations",
                                DESTINATION,
                                "status = 'inactive', "
                                        + "deactivated_at = created_at + interval '1 second', deactivated_by = created_by, "
                                        + "holder_name = 'Changed holder (synthetic)'")
                        .state("23001"),
                Case.violates("payouts.destinations.destinations_keep", "a destination no payout names deleted")
                        .delete("payouts.destinations", INACTIVE)
                        .state("23001"),
                Case.violates("payouts.destinations.destinations_no_truncate", "the destinations truncated")
                        .truncate("payouts.destinations")
                        .saying("payouts.destinations is never truncated")
                        .state("23001"),
                Case.violates("payouts.batch_counters.batch_counters_last_number", "a counter below zero")
                        .update("payouts.batch_counters", OWN, "last_number = -1"),
                Case.violates("payouts.batch_counters.batch_counters_keep", "a counter deleted")
                        .delete("payouts.batch_counters", OWN)
                        .state("23001"),
                Case.violates("payouts.batch_counters.batch_counters_no_truncate", "the counters truncated")
                        .truncate("payouts.batch_counters")
                        .saying("payouts.batch_counters is never truncated")
                        .state("23001"),
                Case.violates("payouts.batches.batches_answered", "answered with no instant of it")
                        .update("payouts.batches", BATCH, "answered_at = NULL"),
                Case.violates("payouts.batches.batches_attempts", "attempts below zero")
                        .update("payouts.batches", BATCH, "send_attempts = -1"),
                Case.violates("payouts.batches.batches_attempts", "status queries below zero")
                        .update("payouts.batches", BATCH, "status_queries = -1"),
                Case.violates("payouts.batches.batches_closed_at_is_id_time", "a closing that is not the id's")
                        .update("payouts.batches", BATCH, "closed_at = closed_at - interval '1 second'"),
                Case.violates("payouts.batches.batches_closed_at_is_id_time", "an id of version 4")
                        .copy("payouts.batches", BATCH, "id", VERSION_4),
                Case.violates("payouts.batches.batches_control_sum_range", "a control sum of zero")
                        .update("payouts.batches", BATCH, "control_sum = 0"),
                Case.violates("payouts.batches.batches_control_sum_range", "a control sum past the largest")
                        .update("payouts.batches", BATCH, "control_sum = 9007199254740992"),
                Case.accepts("payouts.batches.batches_control_sum_range", "the largest control sum, as a new batch")
                        .copy(
                                "payouts.batches",
                                BATCH,
                                "id",
                                "pg_temp.id_like(id)",
                                "number",
                                "1001",
                                "message_id",
                                "message_id || 'N'",
                                "status",
                                "'closed'",
                                "sent_at",
                                "NULL",
                                "bank_file_id",
                                "NULL",
                                "answered_at",
                                "NULL",
                                "control_sum",
                                "9007199254740991"),
                Case.violates("payouts.batches.batches_count_range", "a batch of no payouts")
                        .update("payouts.batches", BATCH, "payout_count = 0"),
                Case.violates("payouts.batches.batches_count_range", "a batch of 10001 payouts")
                        .update("payouts.batches", BATCH, "payout_count = 10001"),
                Case.accepts("payouts.batches.batches_count_range", "a batch of 10000 payouts, as a new batch")
                        .copy(
                                "payouts.batches",
                                BATCH,
                                "id",
                                "pg_temp.id_like(id)",
                                "number",
                                "1001",
                                "message_id",
                                "message_id || 'N'",
                                "status",
                                "'closed'",
                                "sent_at",
                                "NULL",
                                "bank_file_id",
                                "NULL",
                                "answered_at",
                                "NULL",
                                "payout_count",
                                "10000"),
                Case.violates("payouts.batches.batches_currency", "a batch in dollars")
                        .update("payouts.batches", BATCH, "currency = 'USD'"),
                Case.violates("payouts.batches.batches_cutoff_known", "an unknown cutoff")
                        .update("payouts.batches", BATCH, "cutoff = 'bogus'"),
                Case.violates("payouts.batches.batches_file_fingerprint", "a file that is not its fingerprint's")
                        .update("payouts.batches", BATCH, "file_content = file_content || '\\x00'::bytea"),
                Case.violates("payouts.batches.batches_in_order", "sent before it was closed")
                        .update("payouts.batches", BATCH, "sent_at = closed_at - interval '1 second'"),
                Case.violates("payouts.batches.batches_in_order", "answered before it was sent")
                        .update("payouts.batches", BATCH, "answered_at = sent_at - interval '1 second'"),
                Case.violates("payouts.batches.batches_number_positive", "a batch number zero")
                        .update("payouts.batches", BATCH, "number = 0"),
                Case.violates("payouts.batches.batches_participant_format", "a participant of 5 digits")
                        .update("payouts.batches", BATCH, "participant_id = '12345'"),
                Case.violates("payouts.batches.batches_sent", "sent with no bank file")
                        .update("payouts.batches", BATCH, "bank_file_id = NULL"),
                Case.violates("payouts.batches.batches_sent", "closed with a bank file")
                        .update("payouts.batches", BATCH, "status = 'closed', sent_at = NULL, answered_at = NULL"),
                Case.violates("payouts.batches.batches_sent", "closed with an instant of sending")
                        .update("payouts.batches", BATCH, "status = 'closed', bank_file_id = NULL, answered_at = NULL"),
                Case.violates("payouts.batches.batches_status_known", "an unknown status")
                        .update(
                                "payouts.batches",
                                BATCH,
                                "status = 'bogus', sent_at = NULL, bank_file_id = NULL, " + "answered_at = NULL"),
                Case.violates("payouts.batches.batches_message_unique", "two batches with one message")
                        .copy("payouts.batches", BATCH, "id", "pg_temp.id_like(id)", "number", "1001"),
                Case.violates("payouts.batches.batches_number_unique", "two batches with one number")
                        .copy("payouts.batches", BATCH, "id", "pg_temp.id_like(id)", "message_id", "message_id || 'N'"),
                Case.violates("payouts.batches.batches_payout_key", "the key a payout names, twice")
                        .without("payouts.batches", "batches_pkey")
                        .copy("payouts.batches", BATCH, "number", "1001", "message_id", "message_id || 'N'"),
                Case.violates("payouts.batches.batches_checked", "a batch that holds none of the payouts it counts")
                        .copy(
                                "payouts.batches",
                                BATCH,
                                "id",
                                "pg_temp.id_like(id)",
                                "number",
                                "1001",
                                "message_id",
                                "message_id || 'N'",
                                "status",
                                "'closed'",
                                "sent_at",
                                "NULL",
                                "bank_file_id",
                                "NULL",
                                "answered_at",
                                "NULL")
                        .deferred()
                        .state("23514"),
                Case.violates("payouts.batches.batches_move_once", "a batch born answered")
                        .copy(
                                "payouts.batches",
                                BATCH,
                                "id",
                                "pg_temp.id_like(id)",
                                "number",
                                "1001",
                                "message_id",
                                "message_id || 'N'")
                        .saying("every batch is born closed")
                        .state("23514"),
                Case.violates("payouts.batches.batches_move_once", "an answered batch sent back")
                        .update("payouts.batches", BATCH, "status = 'sent', answered_at = NULL")
                        .saying("cannot become")
                        .state("23001"),
                Case.violates("payouts.batches.batches_move_once", "a sent batch's bank file changed")
                        .update("payouts.batches", BATCH, "bank_file_id = bank_file_id || 'X'")
                        .saying("keeps what each of its steps set")
                        .state("23001"),
                Case.violates("payouts.batches.batches_move_once", "a sent batch's instant of sending changed")
                        .update("payouts.batches", BATCH, "sent_at = sent_at + interval '1 millisecond'")
                        .saying("keeps what each of its steps set")
                        .state("23001"),
                Case.violates("payouts.batches.batches_keep", "a batch's file name changed")
                        .update("payouts.batches", BATCH, "file_name = file_name || '.old'")
                        .state("23001"),
                Case.violates("payouts.batches.batches_keep", "a batch no payout sits in deleted")
                        .copy(
                                "payouts.batches",
                                BATCH,
                                "id",
                                "pg_temp.id_like(id)",
                                "number",
                                "1001",
                                "message_id",
                                "message_id || 'N'",
                                "status",
                                "'closed'",
                                "sent_at",
                                "NULL",
                                "bank_file_id",
                                "NULL",
                                "answered_at",
                                "NULL")
                        .delete("payouts.batches", COPIED_BATCH)
                        .state("23001"),
                Case.violates("payouts.batches.batches_no_truncate", "the batches truncated")
                        .truncate("payouts.batches")
                        .saying("payouts.batches is never truncated")
                        .state("23001"),
                Case.violates("payouts.payouts.payouts_amount_range", "an amount of zero")
                        .update("payouts.payouts", PAID, "amount = 0"),
                Case.violates("payouts.payouts.payouts_amount_range", "an amount past the largest")
                        .update("payouts.payouts", PAID, "amount = 1000000000000000"),
                Case.accepts("payouts.payouts.payouts_amount_range", "amounts of 1 and the largest, as new payouts")
                        .copy("ledger.entries", REQUEST_ENTRY, "id", "pg_temp.id_like(id)", "origin_id", NEW_PAYOUT)
                        .copy("ledger.entries", REQUEST_ENTRY, "id", "pg_temp.id_like(id)", "origin_id", OTHER_PAYOUT)
                        .copy(
                                "payouts.payouts",
                                CANCELLED,
                                "id",
                                NEW_PAYOUT,
                                "requested_at",
                                "uuid_extract_timestamp(" + NEW_PAYOUT + ")",
                                "status",
                                "'requested'",
                                "credited_to",
                                "NULL",
                                "cancelled_at",
                                "NULL",
                                "cancelled_by",
                                "NULL",
                                "cancellation_entry_id",
                                "NULL",
                                "request_entry_id",
                                NEW_REQUEST,
                                "amount",
                                "1")
                        .copy(
                                "payouts.payouts",
                                CANCELLED,
                                "id",
                                OTHER_PAYOUT,
                                "requested_at",
                                "uuid_extract_timestamp(" + OTHER_PAYOUT + ")",
                                "status",
                                "'requested'",
                                "credited_to",
                                "NULL",
                                "cancelled_at",
                                "NULL",
                                "cancelled_by",
                                "NULL",
                                "cancellation_entry_id",
                                "NULL",
                                "request_entry_id",
                                OTHER_REQUEST,
                                "amount",
                                "999999999999999"),
                Case.violates("payouts.payouts.payouts_answered", "paid with no answer from the bank")
                        .update("payouts.payouts", PAID, "answer_message_id = NULL"),
                Case.violates("payouts.payouts.payouts_batch_position_range", "a position zero in its batch")
                        .update("payouts.payouts", PAID, "batch_position = 0"),
                Case.violates("payouts.payouts.payouts_batched", "paid outside any batch")
                        .update("payouts.payouts", PAID, "batch_id = NULL"),
                Case.violates("payouts.payouts.payouts_batched", "in a batch with no instant of it")
                        .update("payouts.payouts", PAID, "batched_at = NULL"),
                Case.violates("payouts.payouts.payouts_cancelled", "paid with an instant of cancelling")
                        .update("payouts.payouts", PAID, "cancelled_at = requested_at"),
                Case.violates("payouts.payouts.payouts_cancelled", "cancelled with no entry of it")
                        .update("payouts.payouts", CANCELLED, "cancellation_entry_id = NULL"),
                Case.violates("payouts.payouts.payouts_credited_back", "paid and credited back")
                        .update("payouts.payouts", PAID, "credited_to = 'wallet'"),
                Case.violates("payouts.payouts.payouts_credited_back", "rejected and credited nowhere")
                        .update("payouts.payouts", REJECTED, "credited_to = NULL"),
                Case.violates("payouts.payouts.payouts_credited_to_known", "credited back to an unknown place")
                        .update("payouts.payouts", REJECTED, "credited_to = 'bank'"),
                Case.violates("payouts.payouts.payouts_currency", "a payout in dollars")
                        .update("payouts.payouts", PAID, "currency = 'USD'"),
                Case.violates("payouts.payouts.payouts_in_order", "paid before it was sent")
                        .update("payouts.payouts", PAID, "paid_at = sent_at - interval '1 second'"),
                Case.violates("payouts.payouts.payouts_in_order", "returned before it was paid")
                        .update("payouts.payouts", RETURNED, "returned_at = paid_at - interval '1 second'"),
                Case.violates("payouts.payouts.payouts_in_order", "cancelled before it was asked for")
                        .update("payouts.payouts", CANCELLED, "cancelled_at = requested_at - interval '1 second'"),
                Case.violates("payouts.payouts.payouts_paid", "paid with no instant of it")
                        .update("payouts.payouts", PAID, "paid_at = NULL"),
                Case.violates("payouts.payouts.payouts_paid", "paid with no settlement entry")
                        .update("payouts.payouts", PAID, "settlement_entry_id = NULL"),
                Case.violates("payouts.payouts.payouts_reason_known", "a reason the bank does not give")
                        .update("payouts.payouts", REJECTED, "reason = 'XX01'"),
                Case.violates("payouts.payouts.payouts_reason_where_answered", "a paid payout with a reason")
                        .update("payouts.payouts", PAID, "reason = 'AC01'"),
                Case.violates("payouts.payouts.payouts_reason_where_answered", "a rejection with no reason")
                        .update("payouts.payouts", REJECTED, "reason = NULL"),
                Case.violates("payouts.payouts.payouts_rejected", "paid with an instant of rejection")
                        .update("payouts.payouts", PAID, "rejected_at = sent_at"),
                Case.violates("payouts.payouts.payouts_rejected", "rejected with no entry of it")
                        .update("payouts.payouts", REJECTED, "rejection_entry_id = NULL"),
                Case.violates("payouts.payouts.payouts_requested_at_is_id_time", "a request that is not the id's")
                        .update("payouts.payouts", PAID, "requested_at = requested_at - interval '1 second'"),
                Case.violates("payouts.payouts.payouts_requested_at_is_id_time", "an id of version 4")
                        .copy("payouts.payouts", PAID, "id", VERSION_4),
                Case.violates("payouts.payouts.payouts_returned", "paid with an instant of return")
                        .update("payouts.payouts", PAID, "returned_at = paid_at"),
                Case.violates("payouts.payouts.payouts_returned", "returned with no notice from the bank")
                        .update("payouts.payouts", RETURNED, "return_message_id = NULL"),
                Case.violates("payouts.payouts.payouts_sent", "paid with no instant of sending")
                        .update("payouts.payouts", PAID, "sent_at = NULL"),
                Case.violates("payouts.payouts.payouts_status_known", "an unknown status")
                        .update(
                                "payouts.payouts",
                                CANCELLED,
                                "status = 'bogus', credited_to = NULL, "
                                        + "cancelled_at = NULL, cancelled_by = NULL, cancellation_entry_id = NULL"),
                Case.violates("payouts.payouts.payouts_batch_position_unique", "two payouts at one place of a batch")
                        .copy("payouts.payouts", PAID, "id", "pg_temp.id_like(id)"),
                Case.violates("payouts.payouts.payouts_answer_key", "the key an answer names, twice")
                        .without("payouts.payouts", "payouts_pkey")
                        .copy("payouts.payouts", CANCELLED),
                Case.violates("payouts.payouts.payouts_wallet_fk", "a payout of a wallet that does not exist")
                        .update("payouts.payouts", PAID, "wallet_id = uuidv7()"),
                Case.violates("payouts.payouts.payouts_destination_fk", "a payout to another wallet's destination")
                        .copy(
                                "payouts.destinations",
                                DESTINATION,
                                "id",
                                NEW_DESTINATION,
                                "created_at",
                                "uuid_extract_timestamp(" + NEW_DESTINATION + ")",
                                "wallet_id",
                                OTHER_WALLET)
                        .update("payouts.payouts", PAID, "destination_id = " + NEW_DESTINATION),
                Case.violates("payouts.payouts.payouts_batch_fk", "a payout in a batch that does not exist")
                        .update("payouts.payouts", PAID, "batch_id = uuidv7()"),
                Case.violates("payouts.payouts.payouts_request_entry_fk", "a request named by an entry of another step")
                        .update("payouts.payouts", PAID, "request_entry_id = settlement_entry_id"),
                Case.violates("payouts.payouts.payouts_request_entry_fk", "a request named by another payout's entry")
                        .update(
                                "payouts.payouts",
                                PAID,
                                "request_entry_id = (SELECT request_entry_id " + "FROM payouts.payouts WHERE "
                                        + REJECTED + ")"),
                Case.violates("payouts.payouts.payouts_cancellation_entry_fk", "a cancellation named by its request")
                        .update("payouts.payouts", CANCELLED, "cancellation_entry_id = request_entry_id"),
                Case.violates("payouts.payouts.payouts_settlement_entry_fk", "a settlement named by its request")
                        .update("payouts.payouts", PAID, "settlement_entry_id = request_entry_id"),
                Case.violates("payouts.payouts.payouts_rejection_entry_fk", "a rejection named by its request")
                        .update("payouts.payouts", REJECTED, "rejection_entry_id = request_entry_id"),
                Case.violates("payouts.payouts.payouts_return_entry_fk", "a return named by its request")
                        .update("payouts.payouts", RETURNED, "return_entry_id = request_entry_id"),
                Case.violates("payouts.payouts.payouts_move_once", "a payout born cancelled")
                        .copy("ledger.entries", REQUEST_ENTRY, "id", "pg_temp.id_like(id)", "origin_id", NEW_PAYOUT)
                        .copy(
                                "ledger.entries",
                                CANCELLATION_ENTRY,
                                "id",
                                "pg_temp.id_like(id)",
                                "origin_id",
                                NEW_PAYOUT)
                        .copy(
                                "payouts.payouts",
                                CANCELLED,
                                "id",
                                NEW_PAYOUT,
                                "requested_at",
                                "uuid_extract_timestamp(" + NEW_PAYOUT + ")",
                                "request_entry_id",
                                NEW_REQUEST,
                                "cancellation_entry_id",
                                NEW_CANCELLATION)
                        .saying("every payout is born requested")
                        .state("23514"),
                Case.violates("payouts.payouts.payouts_move_once", "a cancelled payout asked for again")
                        .update(
                                "payouts.payouts",
                                CANCELLED,
                                "status = 'requested', credited_to = NULL, "
                                        + "cancelled_at = NULL, cancelled_by = NULL, cancellation_entry_id = NULL")
                        .saying("cannot become")
                        .state("23001"),
                Case.violates("payouts.payouts.payouts_move_once", "a returned payout made paid again")
                        .update(
                                "payouts.payouts",
                                RETURNED,
                                "status = 'paid', reason = NULL, credited_to = NULL, "
                                        + "returned_at = NULL, return_message_id = NULL, return_entry_id = NULL")
                        .saying("cannot become")
                        .state("23001"),
                Case.violates("payouts.payouts.payouts_move_once", "a paid payout's instant of payment changed")
                        .update("payouts.payouts", PAID, "paid_at = paid_at + interval '1 second'")
                        .saying("keeps what each of its steps set")
                        .state("23001"),
                Case.violates("payouts.payouts.payouts_move_once", "a rejection's reason changed")
                        .update("payouts.payouts", REJECTED, "reason = 'AC04'")
                        .saying("keeps what each of its steps set")
                        .state("23001"),
                Case.violates("payouts.payouts.payouts_keep", "a payout's amount changed")
                        .update("payouts.payouts", PAID, "amount = amount + 1")
                        .state("23001"),
                Case.violates("payouts.payouts.payouts_keep", "a payout nothing names deleted")
                        .delete("payouts.payouts", CANCELLED)
                        .state("23001"),
                Case.violates("payouts.payouts.payouts_set_once", "a rejection's instant changed")
                        .update("payouts.payouts", REJECTED, "rejected_at = rejected_at + interval '1 second'")
                        .saying("is set once and never changes")
                        .state("23001"),
                Case.violates("payouts.payouts.payouts_set_once", "a return's instant changed")
                        .update("payouts.payouts", RETURNED, "returned_at = returned_at + interval '1 second'")
                        .saying("is set once and never changes")
                        .state("23001"),
                Case.violates("payouts.payouts.payouts_set_once", "a return's notice changed")
                        .update("payouts.payouts", RETURNED, "return_message_id = return_message_id || 'X'")
                        .saying("is set once and never changes")
                        .state("23001"),
                Case.violates("payouts.payouts.payouts_set_once", "a cancellation's instant changed")
                        .update("payouts.payouts", CANCELLED, "cancelled_at = cancelled_at + interval '1 second'")
                        .saying("is set once and never changes")
                        .state("23001"),
                Case.violates("payouts.payouts.payouts_set_once", "who cancelled a payout changed")
                        .update("payouts.payouts", CANCELLED, "cancelled_by = uuidv7()")
                        .saying("is set once and never changes")
                        .state("23001"),
                Case.accepts("payouts.payouts.payouts_set_once", "a paid payout returned: its return's columns set")
                        .copy("ledger.entries", RETURN_ENTRY, "id", "pg_temp.id_like(id)", "origin_id", "${paidPayout}")
                        .update(
                                "payouts.payouts",
                                PAID,
                                "status = 'returned', reason = 'AC04', "
                                        + "credited_to = 'wallet', returned_at = paid_at + interval '1 second', "
                                        + "return_message_id = 'RTN-EDGE', return_entry_id = (SELECT id FROM ledger.entries "
                                        + "WHERE origin_id = ${paidPayout} AND kind = 'payout_return')"),
                Case.violates("payouts.payouts.payouts_no_truncate", "the payouts truncated")
                        .truncate("payouts.payouts")
                        .saying("payouts.payouts is never truncated")
                        .state("23001"),
                Case.violates("payouts.bank_cursors.bank_cursors_last_sequence", "a cursor below zero")
                        .update("payouts.bank_cursors", OWN, "last_sequence = -1"),
                Case.violates("payouts.bank_cursors.bank_cursors_keep", "a cursor's participant changed")
                        .update("payouts.bank_cursors", OWN, "participant_id = '999999'")
                        .state("23001"),
                Case.violates("payouts.bank_cursors.bank_cursors_keep", "a cursor deleted")
                        .delete("payouts.bank_cursors", OWN)
                        .state("23001"),
                Case.accepts("payouts.bank_cursors.bank_cursors_keep", "a cursor moved forward")
                        .update(
                                "payouts.bank_cursors",
                                OWN,
                                "last_sequence = last_sequence + 1, "
                                        + "polled_at = polled_at + interval '1 second', "
                                        + "updated_at = updated_at + interval '1 second'"),
                Case.violates("payouts.bank_cursors.bank_cursors_no_truncate", "the cursors truncated")
                        .truncate("payouts.bank_cursors")
                        .saying("payouts.bank_cursors is never truncated")
                        .state("23001"),
                Case.violates("payouts.bank_files.bank_files_applied", "applied with no instant of it")
                        .update("payouts.bank_files", FILE, "applied_at = NULL"),
                Case.violates("payouts.bank_files.bank_files_fingerprint", "a file that is not its fingerprint's")
                        .update("payouts.bank_files", FILE, "content = content || '\\x00'::bytea"),
                Case.violates("payouts.bank_files.bank_files_received_at_is_id_time", "a receipt that is not the id's")
                        .update("payouts.bank_files", FILE, "received_at = received_at + interval '1 second'"),
                Case.violates("payouts.bank_files.bank_files_received_at_is_id_time", "an id of version 4")
                        .copy("payouts.bank_files", FILE, "id", VERSION_4),
                Case.violates("payouts.bank_files.bank_files_status_known", "an unknown status")
                        .update("payouts.bank_files", FILE, "status = 'bogus'"),
                Case.violates("payouts.bank_files.bank_files_type_known", "a type the bank does not publish")
                        .update("payouts.bank_files", FILE, "file_type = 'camt.053.001.08'"),
                Case.violates("payouts.bank_files.bank_files_bank_id_unique", "one file of the bank taken twice")
                        .copy(
                                "payouts.bank_files",
                                FILE,
                                "id",
                                "pg_temp.id_like(id)",
                                "sequence",
                                "99",
                                "status",
                                "'received'",
                                "applied_at",
                                "NULL"),
                Case.violates("payouts.bank_files.bank_files_sequence_unique", "two files at one place of the outbox")
                        .copy(
                                "payouts.bank_files",
                                FILE,
                                "id",
                                "pg_temp.id_like(id)",
                                "bank_file_id",
                                "bank_file_id || 'X'",
                                "status",
                                "'received'",
                                "applied_at",
                                "NULL"),
                Case.violates("payouts.bank_files.bank_files_one_applied", "one message of the bank applied twice")
                        .copy(
                                "payouts.bank_files",
                                FILE,
                                "id",
                                "pg_temp.id_like(id)",
                                "bank_file_id",
                                "bank_file_id || 'X'",
                                "sequence",
                                "99"),
                Case.accepts("payouts.bank_files.bank_files_one_applied", "a copy of an applied message, as repeated")
                        .copy(
                                "payouts.bank_files",
                                FILE,
                                "id",
                                "pg_temp.id_like(id)",
                                "bank_file_id",
                                "bank_file_id || 'X'",
                                "sequence",
                                "99",
                                "status",
                                "'repeated'"),
                Case.violates("payouts.bank_files.bank_files_keep", "a file's message changed")
                        .update("payouts.bank_files", FILE, "message_id = message_id || 'X'")
                        .state("23001"),
                Case.violates("payouts.bank_files.bank_files_keep", "a file nothing answers from deleted")
                        .copy(
                                "payouts.bank_files",
                                FILE,
                                "id",
                                "pg_temp.id_like(id)",
                                "bank_file_id",
                                "bank_file_id || 'X'",
                                "sequence",
                                "99",
                                "status",
                                "'received'",
                                "applied_at",
                                "NULL")
                        .delete("payouts.bank_files", COPIED_FILE)
                        .state("23001"),
                Case.violates("payouts.bank_files.bank_files_no_truncate", "the bank's files truncated")
                        .truncate("payouts.bank_files")
                        .saying("payouts.bank_files is never truncated")
                        .state("23001"),
                Case.violates("payouts.bank_answers.bank_answers_answer_known", "an unknown answer")
                        .update("payouts.bank_answers", ANSWER, "answer = 'bogus'"),
                Case.violates("payouts.bank_answers.bank_answers_outcome_known", "an unknown outcome")
                        .update("payouts.bank_answers", ANSWER, "outcome = 'bogus'"),
                Case.violates("payouts.bank_answers.bank_answers_payout", "an answer of no payout that names one")
                        .update("payouts.bank_answers", ANSWER, "outcome = 'unknown'"),
                Case.violates("payouts.bank_answers.bank_answers_payout", "an applied answer that names no payout")
                        .update("payouts.bank_answers", ANSWER, "payout_id = NULL"),
                Case.violates("payouts.bank_answers.bank_answers_position_range", "a position zero in its file")
                        .update("payouts.bank_answers", ANSWER, "position = 0"),
                Case.accepts("payouts.bank_answers.bank_answers_position_range", "position 1 of a new file")
                        .copy(
                                "payouts.bank_files",
                                FILE,
                                "id",
                                "pg_temp.id_like(id)",
                                "bank_file_id",
                                "bank_file_id || 'X'",
                                "sequence",
                                "99",
                                "status",
                                "'received'",
                                "applied_at",
                                "NULL")
                        .copy(
                                "payouts.bank_answers",
                                ANSWER,
                                "file_id",
                                "(SELECT id FROM payouts.bank_files WHERE " + COPIED_FILE + ")",
                                "position",
                                "1"),
                Case.violates("payouts.bank_answers.bank_answers_reason_known", "a reason the bank does not give")
                        .update("payouts.bank_answers", ANSWER, "reason = 'XX01'"),
                Case.violates("payouts.bank_answers.bank_answers_keep", "an answer's instant changed")
                        .update("payouts.bank_answers", ANSWER, "recorded_at = recorded_at + interval '1 second'")
                        .state("23001"),
                Case.violates("payouts.bank_answers.bank_answers_keep", "an answer deleted")
                        .delete("payouts.bank_answers", ANSWER)
                        .state("23001"),
                Case.violates("payouts.bank_answers.bank_answers_no_truncate", "the bank's answers truncated")
                        .truncate("payouts.bank_answers")
                        .saying("payouts.bank_answers is never truncated")
                        .state("23001"),
                Case.violates("payouts.waiting_returns.waiting_returns_applied", "applied before it arrived")
                        .update("payouts.waiting_returns", WAITING, "applied_at = received_at - interval '1 second'"),
                Case.violates("payouts.waiting_returns.waiting_returns_reason_known", "a reason the bank does not give")
                        .update("payouts.waiting_returns", WAITING, "reason = 'XX01'"),
                Case.violates("payouts.waiting_returns.waiting_returns_payout_fk", "a return of no payout")
                        .update("payouts.waiting_returns", WAITING, "payout_id = uuidv7()"),
                Case.violates("payouts.waiting_returns.waiting_returns_payout_fk", "a return of another organization")
                        .update("payouts.waiting_returns", WAITING, "organization_id = " + OTHER_ORGANIZATION),
                Case.violates("payouts.waiting_returns.waiting_returns_keep", "a waiting return's message changed")
                        .update("payouts.waiting_returns", WAITING, "message_id = message_id || 'X'")
                        .state("23001"),
                Case.violates("payouts.waiting_returns.waiting_returns_keep", "a waiting return deleted")
                        .delete("payouts.waiting_returns", WAITING)
                        .state("23001"),
                Case.violates("payouts.waiting_returns.waiting_returns_no_truncate", "the waiting returns truncated")
                        .truncate("payouts.waiting_returns")
                        .saying("payouts.waiting_returns is never truncated")
                        .state("23001"));
    }
}
