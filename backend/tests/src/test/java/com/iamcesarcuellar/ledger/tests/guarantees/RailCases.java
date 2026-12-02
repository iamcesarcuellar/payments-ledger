package com.iamcesarcuellar.ledger.tests.guarantees;

import java.util.List;

/**
 * The guarantees of the simulator's rail schema: participants, keys, transfers, returns, positions, faults, the
 * settlement day, settlements, settlement files with their lines and differences, the mailbox and the closes.
 */
final class RailCases {

    private static final String LEDGER_PARTICIPANT = "id = '800001'";
    private static final String EXTERNAL_PARTICIPANT = "id = '900001'";
    private static final String OF_THE_PARTICIPANT = "participant_id = '800001'";
    private static final String ACTIVE_KEY = "id = '019b0000-0000-7000-8000-000000000001'";
    private static final String CANCELLED_KEY = "id = '019b0000-0000-7000-8000-000000000002'";
    private static final String SETTLED_TRANSFER = "id = '019b0000-0000-7000-8000-000000000011'";
    private static final String REJECTED_TRANSFER_ID = "'019b0000-0000-7000-8000-000000000012'";
    private static final String REJECTED_TRANSFER = "id = " + REJECTED_TRANSFER_ID;
    private static final String PENDING_TRANSFER_ID = "'019b0000-0000-7000-8000-0000000000f1'";
    private static final String PENDING_TRANSFER = "id = " + PENDING_TRANSFER_ID;
    private static final String SETTLED_RETURN = "id = '019b0000-0000-7000-8000-000000000021'";
    private static final String REJECTED_RETURN = "id = '019b0000-0000-7000-8000-000000000022'";
    private static final String TRANSFER_SETTLEMENT = "id = '019b0000-0000-7000-8000-000000000031'";
    private static final String RETURN_SETTLEMENT = "id = '019b0000-0000-7000-8000-000000000032'";
    private static final String SPARE_SETTLEMENT_ID = "'019b0000-0000-7000-8000-0000000000f2'";
    private static final String SPARE_SETTLEMENT = "id = " + SPARE_SETTLEMENT_ID;
    private static final String STATEMENT = "id = '019b0000-0000-7000-8000-000000000041'";
    private static final String NEXT_STATEMENT_ID = "'019b0000-0000-7000-8000-0000000000f4'";
    private static final String NEXT_STATEMENT = "id = " + NEXT_STATEMENT_ID;
    private static final String LINES = "statement_id = '019b0000-0000-7000-8000-000000000041'";
    private static final String TRANSFER_LINE = LINES + " AND line_no = 1";
    private static final String RETURN_LINE = LINES + " AND line_no = 2";
    private static final String COPY_LINE = LINES + " AND line_no = 3";
    private static final String APPLIED_DIFFERENCE = "id = '019b0000-0000-7000-8000-000000000051'";
    private static final String UNAPPLIED_DIFFERENCE = "id = '019b0000-0000-7000-8000-000000000052'";

    private RailCases() {}

    static List<Case> cases() {
        return List.of(
                Case.violates("rail.participants.participants_id_format", "an identifier of five digits")
                        .copy("rail.participants", EXTERNAL_PARTICIPANT, "id", "'90001'"),
                Case.violates("rail.participants.participants_kind_known", "an unknown kind")
                        .update("rail.participants", EXTERNAL_PARTICIPANT, "kind = 'bank'"),
                Case.violates("rail.participants.participants_name_length", "an empty name")
                        .update("rail.participants", EXTERNAL_PARTICIPANT, "name = ''"),
                Case.violates("rail.participants.participants_name_length", "a name of 141 characters")
                        .update("rail.participants", EXTERNAL_PARTICIPANT, "name = repeat('n', 141)"),
                Case.accepts("rail.participants.participants_name_length", "a name of 140 characters")
                        .update("rail.participants", EXTERNAL_PARTICIPANT, "name = repeat('n', 140)"),
                Case.violates("rail.participants.participants_delivery", "a ledger participant with no address")
                        .update("rail.participants", EXTERNAL_PARTICIPANT, "kind = 'ledger'"),
                Case.violates("rail.participants.participants_delivery", "an external participant with an address")
                        .update(
                                "rail.participants",
                                EXTERNAL_PARTICIPANT,
                                "delivery_url = 'http://127.0.0.1:9/rail/v1', reference = 'other-organization'"),
                Case.violates("rail.participants.participants_delivery", "an external one with a reference only")
                        .update("rail.participants", EXTERNAL_PARTICIPANT, "reference = 'other-organization'"),
                Case.violates("rail.participants.participants_delivery", "an external one with an address only")
                        .update(
                                "rail.participants",
                                EXTERNAL_PARTICIPANT,
                                "delivery_url = 'http://127.0.0.1:9/rail/v1'"),
                Case.violates("rail.participants.participants_delivery", "a ledger participant with no reference")
                        .update("rail.participants", LEDGER_PARTICIPANT, "reference = NULL"),
                Case.violates("rail.participants.participants_reference_unique", "two participants with one reference")
                        .copy("rail.participants", LEDGER_PARTICIPANT, "id", "'800002'"),
                Case.violates("rail.participants.participants_key_sealed", "a ledger participant without its key")
                        .update("rail.participants", LEDGER_PARTICIPANT, "signing_key = NULL"),
                Case.violates("rail.participants.participants_key_sealed", "a ledger participant's key kept as it is")
                        .update(
                                "rail.participants",
                                LEDGER_PARTICIPANT,
                                "signing_key = 'c3ludGhldGljLWtleS1vZi10aGUtdGVzdHMtMzJieXQ'"),
                Case.violates("rail.participants.participants_key_sealed", "the external participant with a key")
                        .update(
                                "rail.participants",
                                EXTERNAL_PARTICIPANT,
                                "signing_key = 'v1.tests-1.' || repeat('A', 60)"),
                Case.accepts("rail.participants.participants_key_sealed", "a key sealed again under another key")
                        .update(
                                "rail.participants",
                                LEDGER_PARTICIPANT,
                                "signing_key = 'v1.tests-2.' || repeat('A', 60)"),
                Case.violates("rail.directory_keys.directory_keys_type_known", "an unknown key type")
                        .update("rail.directory_keys", ACTIVE_KEY, "key_type = 'iban'"),
                Case.violates("rail.directory_keys.directory_keys_status_known", "an unknown status")
                        .update("rail.directory_keys", ACTIVE_KEY, "status = 'blocked'"),
                Case.violates("rail.directory_keys.directory_keys_cancelled", "cancelled with no instant")
                        .update("rail.directory_keys", ACTIVE_KEY, "status = 'cancelled'"),
                Case.violates("rail.directory_keys.directory_keys_cancelled", "active with an instant of cancelling")
                        .update("rail.directory_keys", ACTIVE_KEY, "cancelled_at = now()"),
                Case.violates("rail.directory_keys.directory_keys_merchant_code", "a merchant code of no merchant")
                        .update("rail.directory_keys", CANCELLED_KEY, "merchant = false"),
                Case.violates("rail.directory_keys.directory_keys_one_owner", "one active key for two accounts")
                        .copy(
                                "rail.directory_keys",
                                ACTIVE_KEY,
                                "id",
                                "uuidv7()",
                                "account_reference",
                                "'ACC-FIXTURE-9'"),
                Case.accepts("rail.directory_keys.directory_keys_one_owner", "a cancelled key registered again")
                        .copy(
                                "rail.directory_keys",
                                CANCELLED_KEY,
                                "id",
                                "uuidv7()",
                                "status",
                                "'active'",
                                "cancelled_at",
                                "NULL"),
                Case.violates("rail.transfers.transfers_answer_known", "an unknown answer of the creditor")
                        .update("rail.transfers", SETTLED_TRANSFER, "creditor_answer = 'ACTC'"),
                Case.violates("rail.transfers.transfers_channel_known", "an unknown channel")
                        .update("rail.transfers", SETTLED_TRANSFER, "channel = 'nfc'"),
                Case.violates("rail.transfers.transfers_deadline", "a deadline at the instant of acceptance")
                        .update("rail.transfers", SETTLED_TRANSFER, "deadline_at = accepted_at"),
                Case.violates("rail.transfers.transfers_deadline", "a deadline 21 seconds after acceptance")
                        .update(
                                "rail.transfers",
                                SETTLED_TRANSFER,
                                "deadline_at = accepted_at + interval '21 seconds'"),
                Case.accepts("rail.transfers.transfers_deadline", "a deadline of 20 seconds, as a new transfer")
                        .copy(
                                "rail.transfers",
                                SETTLED_TRANSFER,
                                "id",
                                "uuidv7()",
                                "end_to_end_id",
                                "'E2EFIXTURE0091'",
                                "delivery_message_id",
                                "'DLVFIXTURE0091'",
                                "deadline_at",
                                "accepted_at + interval '20 seconds'"),
                Case.violates("rail.transfers.transfers_reason_known", "an unknown reason")
                        .update("rail.transfers", REJECTED_TRANSFER, "reason = 'XX99'"),
                Case.violates("rail.transfers.transfers_reason_where_rejected", "a rejection with no reason")
                        .update("rail.transfers", REJECTED_TRANSFER, "reason = NULL"),
                Case.violates("rail.transfers.transfers_reason_where_rejected", "a settled transfer with a reason")
                        .update("rail.transfers", SETTLED_TRANSFER, "reason = 'AC04'"),
                Case.violates("rail.transfers.transfers_resolution", "settled with no instant of resolution")
                        .update("rail.transfers", SETTLED_TRANSFER, "resolved_at = NULL"),
                Case.violates("rail.transfers.transfers_settled_in_time", "settled at its deadline")
                        .update("rail.transfers", SETTLED_TRANSFER, "resolved_at = deadline_at"),
                Case.violates("rail.transfers.transfers_settled_in_time", "settled to no creditor")
                        .update("rail.transfers", SETTLED_TRANSFER, "creditor_participant = NULL"),
                Case.violates("rail.transfers.transfers_settled_in_time", "settled for zero pesos")
                        .update("rail.transfers", SETTLED_TRANSFER, "amount = 0"),
                Case.accepts("rail.transfers.transfers_settled_in_time", "settled 1 ms before its deadline")
                        .copy(
                                "rail.transfers",
                                SETTLED_TRANSFER,
                                "id",
                                "uuidv7()",
                                "end_to_end_id",
                                "'E2EFIXTURE0092'",
                                "delivery_message_id",
                                "'DLVFIXTURE0092'",
                                "resolved_at",
                                "deadline_at - interval '1 millisecond'"),
                Case.violates("rail.transfers.transfers_status_known", "an unknown status")
                        .update("rail.transfers", SETTLED_TRANSFER, "status = 'reversed'"),
                Case.violates("rail.transfers.transfers_timeout_after_deadline", "a timeout before the deadline")
                        .update("rail.transfers", REJECTED_TRANSFER, "reason = 'AB05'"),
                Case.accepts("rail.transfers.transfers_timeout_after_deadline", "a timeout at the deadline")
                        .copy(
                                "rail.transfers",
                                REJECTED_TRANSFER,
                                "id",
                                "uuidv7()",
                                "end_to_end_id",
                                "'E2EFIXTURE0093'",
                                "delivery_message_id",
                                "'DLVFIXTURE0093'",
                                "reason",
                                "'AB05'",
                                "resolved_at",
                                "deadline_at"),
                Case.violates("rail.transfers.transfers_end_to_end_unique", "one end-to-end id twice from one payer")
                        .copy(
                                "rail.transfers",
                                SETTLED_TRANSFER,
                                "id",
                                "uuidv7()",
                                "delivery_message_id",
                                "'DLVFIXTURE0094'"),
                Case.accepts("rail.transfers.transfers_end_to_end_unique", "one end-to-end id from two payers")
                        .copy(
                                "rail.transfers",
                                SETTLED_TRANSFER,
                                "id",
                                "uuidv7()",
                                "delivery_message_id",
                                "'DLVFIXTURE0095'",
                                "debtor_participant",
                                "'800001'"),
                Case.violates("rail.transfers.transfers_delivery_message_unique", "one delivery message twice")
                        .copy(
                                "rail.transfers",
                                SETTLED_TRANSFER,
                                "id",
                                "uuidv7()",
                                "end_to_end_id",
                                "'E2EFIXTURE0096'"),
                Case.violates("rail.transfers.transfers_resolve_once", "a transfer deleted")
                        .delete("rail.transfers", REJECTED_TRANSFER)
                        .state("23001")
                        .saying("never deleted"),
                Case.violates("rail.transfers.transfers_resolve_once", "a rejected transfer settled")
                        .update("rail.transfers", REJECTED_TRANSFER, "status = 'settled', reason = NULL")
                        .state("23001")
                        .saying("cannot become"),
                Case.violates("rail.transfers.transfers_resolve_once", "a settled transfer made pending again")
                        .update("rail.transfers", SETTLED_TRANSFER, "status = 'pending', resolved_at = NULL")
                        .state("23001")
                        .saying("cannot become"),
                Case.violates("rail.transfers.transfers_resolve_once", "a resolution moved")
                        .update("rail.transfers", SETTLED_TRANSFER, "resolved_at = resolved_at - interval '1 second'")
                        .state("23001")
                        .saying("resolved already"),
                Case.violates("rail.transfers.transfers_resolve_once", "a rejection's reason changed")
                        .update("rail.transfers", REJECTED_TRANSFER, "reason = 'AC03'")
                        .state("23001")
                        .saying("resolved already"),
                Case.violates("rail.transfers.transfers_resolve_once", "an amount changed")
                        .update("rail.transfers", SETTLED_TRANSFER, "amount = amount + 1")
                        .state("23001")
                        .saying("only the processing"),
                Case.accepts("rail.transfers.transfers_resolve_once", "a rejection notified")
                        .update("rail.transfers", REJECTED_TRANSFER, "notified_at = now()"),
                Case.accepts("rail.transfers.transfers_resolve_once", "a pending transfer settled")
                        .copy(
                                "rail.transfers",
                                SETTLED_TRANSFER,
                                "id",
                                PENDING_TRANSFER_ID,
                                "end_to_end_id",
                                "'E2EFIXTURE0097'",
                                "delivery_message_id",
                                "'DLVFIXTURE0097'",
                                "status",
                                "'pending'",
                                "resolved_at",
                                "NULL",
                                "notified_at",
                                "NULL")
                        .update(
                                "rail.transfers",
                                PENDING_TRANSFER,
                                "status = 'settled', resolved_at = accepted_at + interval '1 second'"),
                Case.violates("rail.returns.returns_status_known", "an unknown status")
                        .update("rail.returns", SETTLED_RETURN, "status = 'pending'"),
                Case.violates("rail.returns.returns_rejection", "a rejection with no reason")
                        .update("rail.returns", REJECTED_RETURN, "rejection_reason = NULL"),
                Case.violates("rail.returns.returns_rejection", "a settled return with a rejection reason")
                        .update("rail.returns", SETTLED_RETURN, "rejection_reason = 'AM02'"),
                Case.violates("rail.returns.returns_rejection_known", "an unknown rejection reason")
                        .update("rail.returns", REJECTED_RETURN, "rejection_reason = 'ZZ01'"),
                Case.violates("rail.returns.returns_settled_shape", "a settled return of no transfer")
                        .update("rail.returns", SETTLED_RETURN, "transfer_id = NULL"),
                Case.violates("rail.returns.returns_settled_shape", "a settled return in dollars")
                        .update("rail.returns", SETTLED_RETURN, "currency = 'USD'"),
                Case.violates("rail.returns.returns_settled_shape", "a settled return of zero pesos")
                        .update("rail.returns", SETTLED_RETURN, "amount = 0"),
                Case.accepts("rail.returns.returns_settled_shape", "a rejected return in dollars")
                        .copy(
                                "rail.returns",
                                REJECTED_RETURN,
                                "id",
                                "uuidv7()",
                                "message_id",
                                "'RTNMSGFIXTURE3'",
                                "currency",
                                "'USD'"),
                Case.violates("rail.returns.returns_message_unique", "one message twice")
                        .copy("rail.returns", REJECTED_RETURN, "id", "uuidv7()"),
                Case.violates("rail.returns.returns_checked", "a return changed")
                        .update("rail.returns", REJECTED_RETURN, "reason = 'AC03'")
                        .state("23001")
                        .saying("never change"),
                Case.violates("rail.returns.returns_checked", "a return deleted")
                        .delete("rail.returns", REJECTED_RETURN)
                        .state("23001")
                        .saying("never change"),
                Case.violates("rail.returns.returns_checked", "a return of a transfer that was rejected")
                        .copy(
                                "rail.returns",
                                SETTLED_RETURN,
                                "id",
                                "uuidv7()",
                                "message_id",
                                "'RTNMSGFIXTURE3'",
                                "transfer_id",
                                REJECTED_TRANSFER_ID)
                        .state("23514")
                        .saying("did not receive settled"),
                Case.violates("rail.returns.returns_checked", "a return by a participant that did not receive it")
                        .copy(
                                "rail.returns",
                                SETTLED_RETURN,
                                "id",
                                "uuidv7()",
                                "message_id",
                                "'RTNMSGFIXTURE3'",
                                "participant_id",
                                "'900001'")
                        .state("23514")
                        .saying("did not receive settled"),
                Case.violates("rail.returns.returns_checked", "returns beyond what the transfer settled")
                        .copy(
                                "rail.returns",
                                SETTLED_RETURN,
                                "id",
                                "uuidv7()",
                                "message_id",
                                "'RTNMSGFIXTURE3'",
                                "amount",
                                "100001")
                        .state("23514")
                        .saying("add up to"),
                Case.accepts("rail.returns.returns_checked", "returns up to what the transfer settled")
                        .copy(
                                "rail.returns",
                                SETTLED_RETURN,
                                "id",
                                "uuidv7()",
                                "message_id",
                                "'RTNMSGFIXTURE3'",
                                "amount",
                                "100000"),
                Case.violates("rail.positions.positions_totals", "a total received below zero")
                        .update("rail.positions", OF_THE_PARTICIPANT, "received = -1"),
                Case.violates("rail.positions.positions_totals", "a total sent below zero")
                        .update("rail.positions", OF_THE_PARTICIPANT, "sent = -1"),
                Case.violates("rail.faults.faults_kind_known", "an unknown fault")
                        .copy("rail.faults", "kind = 'reject'", "kind", "'explode'"),
                Case.violates("rail.faults.faults_mode_known", "an unknown mode")
                        .update("rail.faults", "kind = 'reject'", "mode = 'always'"),
                Case.violates("rail.faults.faults_seconds_range", "a negative delay")
                        .update("rail.faults", "kind = 'slow_delivery'", "seconds = -1"),
                Case.violates("rail.faults.faults_seconds_range", "a delay of 121 seconds")
                        .update("rail.faults", "kind = 'slow_delivery'", "seconds = 121"),
                Case.accepts("rail.faults.faults_seconds_range", "delays of 120 and 0 seconds")
                        .update("rail.faults", "kind = 'slow_delivery'", "seconds = 120")
                        .update("rail.faults", "kind = 'slow_delivery'", "seconds = 0"),
                Case.violates("rail.faults.faults_copies_range", "a single copy")
                        .update("rail.faults", "kind = 'duplicate'", "copies = 1"),
                Case.violates("rail.faults.faults_copies_range", "21 copies")
                        .update("rail.faults", "kind = 'duplicate'", "copies = 21"),
                Case.accepts("rail.faults.faults_copies_range", "20 copies and 2 copies")
                        .update("rail.faults", "kind = 'duplicate'", "copies = 20")
                        .update("rail.faults", "kind = 'duplicate'", "copies = 2"),
                Case.violates("rail.settlement_day.settlement_day_one_row", "a second row")
                        .copy("rail.settlement_day", "true", "id", "false"),
                Case.violates("rail.settlement_day.settlement_day_closes", "a negative count of closes")
                        .update("rail.settlement_day", "true", "closes = -1"),
                Case.violates("rail.settlement_day.settlement_day_keep", "the day deleted")
                        .delete("rail.settlement_day", "true")
                        .state("23001"),
                Case.accepts("rail.settlement_day.settlement_day_keep", "the day closed")
                        .update(
                                "rail.settlement_day",
                                "true",
                                "settlement_date = settlement_date + 1, closes = closes + 1, updated_at = now()"),
                Case.violates("rail.settlements.settlements_amount_range", "a settlement of zero pesos")
                        .update("rail.settlements", TRANSFER_SETTLEMENT, "amount = 0"),
                Case.violates("rail.settlements.settlements_amount_range", "a settlement over the limit")
                        .update("rail.settlements", TRANSFER_SETTLEMENT, "amount = 1000000000000000"),
                Case.accepts("rail.settlements.settlements_amount_range", "the largest amount, as a new settlement")
                        .copy(
                                "rail.settlements",
                                TRANSFER_SETTLEMENT,
                                "id",
                                "uuidv7()",
                                "transfer_id",
                                REJECTED_TRANSFER_ID,
                                "reference",
                                REJECTED_TRANSFER_ID,
                                "amount",
                                "999999999999999"),
                Case.violates("rail.settlements.settlements_currency", "a settlement in dollars")
                        .update("rail.settlements", TRANSFER_SETTLEMENT, "currency = 'USD'"),
                Case.violates("rail.settlements.settlements_kind_known", "an unknown kind")
                        .update("rail.settlements", TRANSFER_SETTLEMENT, "kind = 'fee'"),
                Case.violates("rail.settlements.settlements_return_shape", "a return's settlement as a credit")
                        .update("rail.settlements", RETURN_SETTLEMENT, "direction = 'credit'"),
                Case.violates("rail.settlements.settlements_return_shape", "a return's settlement of no return")
                        .update("rail.settlements", RETURN_SETTLEMENT, "return_id = NULL"),
                Case.violates("rail.settlements.settlements_return_shape", "a return's settlement of no transaction")
                        .update("rail.settlements", RETURN_SETTLEMENT, "original_transaction_id = NULL"),
                Case.violates("rail.settlements.settlements_transfer_shape", "a transfer's settlement as a debit")
                        .update("rail.settlements", TRANSFER_SETTLEMENT, "direction = 'debit'"),
                Case.violates("rail.settlements.settlements_transfer_shape", "a reference that is not the transfer")
                        .update("rail.settlements", TRANSFER_SETTLEMENT, "reference = 'OTHER'"),
                Case.violates("rail.settlements.settlements_transfer_once", "one transfer settled twice")
                        .copy("rail.settlements", TRANSFER_SETTLEMENT, "id", "uuidv7()"),
                Case.violates("rail.settlements.settlements_return_once", "one return settled twice")
                        .copy("rail.settlements", RETURN_SETTLEMENT, "id", "uuidv7()"),
                Case.violates("rail.settlements.settlements_keep", "a settlement moved to another day")
                        .update("rail.settlements", TRANSFER_SETTLEMENT, "settlement_date = settlement_date + 1")
                        .state("23001"),
                Case.violates("rail.settlements.settlements_keep", "a settlement no line names deleted")
                        .copy(
                                "rail.settlements",
                                TRANSFER_SETTLEMENT,
                                "id",
                                SPARE_SETTLEMENT_ID,
                                "transfer_id",
                                REJECTED_TRANSFER_ID,
                                "reference",
                                REJECTED_TRANSFER_ID)
                        .delete("rail.settlements", SPARE_SETTLEMENT)
                        .state("23001"),
                Case.violates("rail.statements.statements_closing", "a closing balance that does not add up")
                        .update("rail.statements", STATEMENT, "closing_balance = closing_balance + 1"),
                Case.violates("rail.statements.statements_counts", "a negative count of credits")
                        .update("rail.statements", STATEMENT, "credit_count = -1"),
                Case.violates("rail.statements.statements_fingerprint", "a fingerprint of other content")
                        .update("rail.statements", STATEMENT, "content = convert_to('<Other/>', 'UTF8')"),
                Case.violates("rail.statements.statements_period", "a period that ends as it starts")
                        .update("rail.statements", STATEMENT, "period_to = period_from"),
                Case.violates("rail.statements.statements_sequence_positive", "a file numbered zero")
                        .update("rail.statements", STATEMENT, "sequence = 0"),
                Case.violates("rail.statements.statements_sequence_unique", "two files numbered one")
                        .copy(
                                "rail.statements",
                                STATEMENT,
                                "id",
                                "uuidv7()",
                                "settlement_date",
                                "settlement_date + 1",
                                "message_id",
                                "'STMTFIXTURE0002'"),
                Case.violates("rail.statements.statements_date_unique", "two files of one date")
                        .copy(
                                "rail.statements",
                                STATEMENT,
                                "id",
                                "uuidv7()",
                                "sequence",
                                "2",
                                "message_id",
                                "'STMTFIXTURE0002'"),
                Case.violates("rail.statements.statements_message_unique", "two files with one message")
                        .copy(
                                "rail.statements",
                                STATEMENT,
                                "id",
                                "uuidv7()",
                                "sequence",
                                "2",
                                "settlement_date",
                                "settlement_date + 1"),
                Case.violates("rail.statements.statements_follow", "a first file that does not open at zero")
                        .copy(
                                "rail.statements",
                                STATEMENT,
                                "id",
                                "uuidv7()",
                                "participant_id",
                                "'900001'",
                                "message_id",
                                "'STMTFIXTURE0002'",
                                "opening_balance",
                                "1",
                                "closing_balance",
                                "closing_balance + 1")
                        .state("23514")
                        .saying("not at zero"),
                Case.violates("rail.statements.statements_follow", "a file that does not open at the last closing")
                        .copy(
                                "rail.statements",
                                STATEMENT,
                                "id",
                                "uuidv7()",
                                "sequence",
                                "2",
                                "settlement_date",
                                "settlement_date + 1",
                                "message_id",
                                "'STMTFIXTURE0002'",
                                "period_from",
                                "period_to",
                                "period_to",
                                "period_to + interval '1 day'")
                        .state("23514")
                        .saying("does not follow"),
                Case.violates("rail.statements.statements_follow", "a file that skips a number")
                        .copy(
                                "rail.statements",
                                STATEMENT,
                                "id",
                                "uuidv7()",
                                "sequence",
                                "3",
                                "settlement_date",
                                "settlement_date + 1",
                                "message_id",
                                "'STMTFIXTURE0002'",
                                "period_from",
                                "period_to",
                                "period_to",
                                "period_to + interval '1 day'",
                                "opening_balance",
                                "closing_balance",
                                "closing_balance",
                                "closing_balance + credit_sum - debit_sum")
                        .state("23514")
                        .saying("does not follow"),
                Case.accepts("rail.statements.statements_follow", "the file that follows")
                        .copy(
                                "rail.statements",
                                STATEMENT,
                                "id",
                                "uuidv7()",
                                "sequence",
                                "2",
                                "settlement_date",
                                "settlement_date + 1",
                                "message_id",
                                "'STMTFIXTURE0002'",
                                "period_from",
                                "period_to",
                                "period_to",
                                "period_to + interval '1 day'",
                                "opening_balance",
                                "closing_balance",
                                "closing_balance",
                                "closing_balance + credit_sum - debit_sum"),
                Case.violates("rail.statements.statements_keep", "a file's creation changed")
                        .update("rail.statements", STATEMENT, "created_at = created_at - interval '1 day'")
                        .state("23001"),
                Case.violates("rail.statements.statements_keep", "a file nothing names deleted")
                        .copy(
                                "rail.statements",
                                STATEMENT,
                                "id",
                                NEXT_STATEMENT_ID,
                                "sequence",
                                "2",
                                "settlement_date",
                                "settlement_date + 1",
                                "message_id",
                                "'STMTFIXTURE0002'",
                                "period_from",
                                "period_to",
                                "period_to",
                                "period_to + interval '1 day'",
                                "opening_balance",
                                "closing_balance",
                                "closing_balance",
                                "closing_balance + credit_sum - debit_sum")
                        .delete("rail.statements", NEXT_STATEMENT)
                        .state("23001"),
                Case.violates("rail.statement_lines.statement_lines_amount_range", "a line of zero pesos")
                        .update("rail.statement_lines", TRANSFER_LINE, "amount = 0"),
                Case.accepts("rail.statement_lines.statement_lines_amount_range", "the largest amount, as a new line")
                        .copy(
                                "rail.statement_lines",
                                TRANSFER_LINE,
                                "line_no",
                                "4",
                                "settlement_id",
                                "NULL",
                                "amount",
                                "999999999999999"),
                Case.violates("rail.statement_lines.statement_lines_copy", "a copy of no settlement")
                        .update("rail.statement_lines", COPY_LINE, "settlement_id = NULL"),
                Case.violates("rail.statement_lines.statement_lines_direction", "a transfer's line as a debit")
                        .update("rail.statement_lines", TRANSFER_LINE, "direction = 'debit'"),
                Case.violates("rail.statement_lines.statement_lines_direction_known", "a line in an unknown direction")
                        .update("rail.statement_lines", RETURN_LINE, "direction = 'sideways'"),
                Case.violates("rail.statement_lines.statement_lines_kind_known", "an unknown kind")
                        .update("rail.statement_lines", RETURN_LINE, "kind = 'fee'"),
                Case.violates("rail.statement_lines.statement_lines_number", "a line numbered zero")
                        .update("rail.statement_lines", TRANSFER_LINE, "line_no = 0"),
                Case.violates("rail.statement_lines.statement_lines_settlement_once", "one settlement in two lines")
                        .copy("rail.statement_lines", TRANSFER_LINE, "line_no", "4"),
                Case.accepts("rail.statement_lines.statement_lines_settlement_once", "a second copy of one settlement")
                        .copy("rail.statement_lines", COPY_LINE, "line_no", "4"),
                Case.violates("rail.statement_lines.statement_lines_keep", "a line changed")
                        .update("rail.statement_lines", TRANSFER_LINE, "reference = 'OTHER'")
                        .state("23001"),
                Case.violates("rail.statement_lines.statement_lines_keep", "a line deleted")
                        .delete("rail.statement_lines", RETURN_LINE)
                        .state("23001"),
                Case.violates("rail.statement_requests.statement_requests_range", "a negative count")
                        .update("rail.statement_requests", OF_THE_PARTICIPANT, "omitted = -1"),
                Case.violates("rail.statement_requests.statement_requests_range", "51 late lines")
                        .update("rail.statement_requests", OF_THE_PARTICIPANT, "late = 51"),
                Case.accepts("rail.statement_requests.statement_requests_range", "counts of 0 and 50")
                        .update(
                                "rail.statement_requests",
                                OF_THE_PARTICIPANT,
                                "omitted = 50, phantom = 0, altered = 50, duplicate = 0, late = 50"),
                Case.violates("rail.statement_differences.statement_differences_applied", "applied with no reference")
                        .update("rail.statement_differences", UNAPPLIED_DIFFERENCE, "applied = true"),
                Case.violates("rail.statement_differences.statement_differences_kind_known", "an unknown kind")
                        .update("rail.statement_differences", UNAPPLIED_DIFFERENCE, "kind = 'swapped'"),
                Case.violates("rail.statement_differences.statement_differences_shape", "a duplicate with no amount")
                        .update("rail.statement_differences", APPLIED_DIFFERENCE, "file_amount = NULL"),
                Case.violates("rail.statement_differences.statement_differences_shape", "a phantom of a settlement")
                        .update("rail.statement_differences", APPLIED_DIFFERENCE, "kind = 'phantom'"),
                Case.violates("rail.statement_differences.statement_differences_settlement_once", "a settlement twice")
                        .copy("rail.statement_differences", APPLIED_DIFFERENCE, "id", "uuidv7()"),
                Case.violates("rail.statement_differences.statement_differences_keep", "a difference changed")
                        .update("rail.statement_differences", UNAPPLIED_DIFFERENCE, "note = 'changed'")
                        .state("23001"),
                Case.violates("rail.statement_differences.statement_differences_keep", "a difference deleted")
                        .delete("rail.statement_differences", UNAPPLIED_DIFFERENCE)
                        .state("23001"),
                Case.violates("rail.mailbox.mailbox_sequence_positive", "an entry numbered zero")
                        .copy("rail.mailbox", OF_THE_PARTICIPANT, "sequence", "0"),
                Case.violates("rail.mailbox.mailbox_keep", "an entry marked repeated")
                        .update("rail.mailbox", OF_THE_PARTICIPANT, "repeated = true")
                        .state("23001"),
                Case.violates("rail.mailbox.mailbox_keep", "an entry deleted")
                        .delete("rail.mailbox", OF_THE_PARTICIPANT)
                        .state("23001"),
                Case.violates("rail.mailbox_faults.mailbox_faults_kind_known", "an unknown fault")
                        .copy("rail.mailbox_faults", "true", "kind", "'lost_file'"),
                Case.violates("rail.mailbox_faults.mailbox_faults_mode_known", "an unknown mode")
                        .update("rail.mailbox_faults", "true", "mode = 'always'"),
                Case.violates("rail.mailbox_faults.mailbox_faults_keep", "the fault deleted")
                        .delete("rail.mailbox_faults", "true")
                        .state("23001"),
                Case.accepts("rail.mailbox_faults.mailbox_faults_keep", "the fault switched on")
                        .update("rail.mailbox_faults", "true", "mode = 'on', updated_at = now()"),
                Case.violates("rail.settlement_closes.settlement_closes_counts", "a negative count of files")
                        .update("rail.settlement_closes", "true", "files = -1"),
                Case.violates("rail.settlement_closes.settlement_closes_in_order", "a close that skips a day")
                        .update("rail.settlement_closes", "true", "next_date = settlement_date + 2"),
                Case.violates("rail.settlement_closes.settlement_closes_keep", "a close changed")
                        .update("rail.settlement_closes", "true", "repeated = true")
                        .state("23001"),
                Case.violates("rail.settlement_closes.settlement_closes_keep", "a close deleted")
                        .delete("rail.settlement_closes", "true")
                        .state("23001"));
    }
}
