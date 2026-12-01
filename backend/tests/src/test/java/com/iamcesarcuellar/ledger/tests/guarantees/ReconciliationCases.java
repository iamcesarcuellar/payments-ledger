package com.iamcesarcuellar.ledger.tests.guarantees;

import java.util.Arrays;
import java.util.List;

/** The guarantees of the reconciliation schema: files and their lines, elements, differences and resolutions. */
final class ReconciliationCases {

    /** An identifier of version 4, which holds no instant. */
    private static final String VERSION_4 = "'6f1c2a3b-4d5e-4f60-8a7b-9c0d1e2f3a4b'";

    private static final String PARTICIPANT = "organization_id = ${org}";
    private static final String NEW_ORGANIZATION = "'019b0000-0000-7000-8000-0000000e0c01'";
    private static final String FILE = "organization_id = ${org} AND status = 'reconciled'";
    private static final String WAITING = "organization_id = ${org} AND status = 'waiting_previous'";
    private static final String VALIDATED = "organization_id = ${org} AND status = 'validated'";
    private static final String REJECTED_FILE = "organization_id = ${org} AND status = 'rejected'";
    private static final String[] NO_PHOTO = {
        "reconciled_at",
        "NULL",
        "ledger_balance",
        "NULL",
        "in_transit",
        "NULL",
        "open_amount",
        "NULL",
        "unexplained",
        "NULL",
        "matched_lines",
        "NULL",
        "differences",
        "NULL"
    };
    private static final String[] AS_WAITING = plus(
            NO_PHOTO,
            "id",
            "pg_temp.id_like(id)",
            "message_id",
            "message_id || '-w'",
            "sequence",
            "2",
            "status",
            "'waiting_previous'",
            "validated_at",
            "NULL");
    private static final String[] AS_VALIDATED =
            plus(AS_WAITING, "status", "'validated'", "validated_at", "received_at");
    private static final String[] AS_REJECTED = plus(
            NO_PHOTO,
            "id",
            "pg_temp.id_like(id)",
            "message_id",
            "message_id || '-r'",
            "status",
            "'rejected'",
            "rejection_reason",
            "'synthetic rejection'",
            "validated_at",
            "NULL");
    private static final String PHOTO_CLEARED = "reconciled_at = NULL, ledger_balance = NULL, in_transit = NULL, "
            + "open_amount = NULL, unexplained = NULL, matched_lines = NULL, differences = NULL";
    private static final String VALIDATING = "status = 'validated', validated_at = received_at";
    private static final String RECONCILED = "status = 'reconciled', validated_at = received_at, "
            + "reconciled_at = received_at, ledger_balance = 0, in_transit = 0, open_amount = 0, unexplained = 0, "
            + "matched_lines = 0, differences = '{}'";
    private static final String RECEIPT = "organization_id = ${org}";
    private static final String FILE_LINE = "organization_id = ${org} AND line_no = 1";
    private static final String LEDGER_LINE = "organization_id = ${org} AND origin_id = ${customerPayment}";
    private static final String ELEMENT_LINE = "entry_id IN (SELECT entry_id FROM reconciliation.ledger_lines "
            + "WHERE organization_id = ${org} AND origin_id = ${customerPayment})";
    private static final String OPEN = "id = ${difference}";
    private static final String[] NEW_DIFFERENCE = {"id", "pg_temp.id_like(id)", "element", "element || '-2'"};
    private static final String SECOND_OPEN = "organization_id = ${org} AND status = 'open' AND id <> ${difference}";
    private static final String CLOSED = "organization_id = ${org} AND status = 'closed'";
    private static final String CLOSED_ID =
            "(SELECT id FROM reconciliation.differences " + "WHERE organization_id = ${org} AND status = 'closed')";
    private static final String CLOSING = "status = 'closed', closed_at = opened_at + interval '1 second', ";
    private static final String DIFFERENCE_LINE =
            "difference_id IN (SELECT id FROM reconciliation.differences " + "WHERE organization_id = ${org})";
    private static final String PENDING = "id = ${pendingResolution}";
    private static final String APPROVED = "id = ${approvedResolution}";
    private static final String REJECTED = "id = ${rejectedResolution}";
    private static final String SECOND_PENDING =
            "organization_id = ${org} AND status = 'pending' " + "AND difference_id <> ${difference}";
    private static final String DECIDING = "decided_at = proposed_at + interval '1 second'";
    private static final String ANOTHER_MEMBER =
            "(SELECT decided_by FROM reconciliation.resolutions " + "WHERE id = ${rejectedResolution})";
    private static final String EVENT = "difference_id = ${difference} AND what = 'opened'";

    private ReconciliationCases() {}

    /** A copy's columns and expressions followed by more; a column named twice takes its last expression. */
    private static String[] plus(String[] columnsAndExpressions, String... more) {
        String[] all = Arrays.copyOf(columnsAndExpressions, columnsAndExpressions.length + more.length);
        System.arraycopy(more, 0, all, columnsAndExpressions.length, more.length);
        return all;
    }

    static List<Case> cases() {
        return List.of(
                Case.violates(
                                "reconciliation.participants.participants_participant_format",
                                "a participant of five digits")
                        .update("reconciliation.participants", PARTICIPANT, "participant_id = '10001'"),
                Case.violates(
                                "reconciliation.participants.participants_participant_format",
                                "a participant with a letter")
                        .update("reconciliation.participants", PARTICIPANT, "participant_id = 'P00001'"),
                Case.violates("reconciliation.participants.participants_last_sequence", "a cursor below zero")
                        .update("reconciliation.participants", PARTICIPANT, "last_sequence = -1"),
                Case.accepts("reconciliation.participants.participants_last_sequence", "a cursor at zero")
                        .update("reconciliation.participants", PARTICIPANT, "last_sequence = 0"),
                Case.violates(
                                "reconciliation.participants.participants_participant_unique",
                                "one participant for two organizations")
                        .copy("reconciliation.participants", PARTICIPANT, "organization_id", "uuidv7()"),
                Case.violates("reconciliation.participants.participants_keep", "a clearing account changed")
                        .update("reconciliation.participants", PARTICIPANT, "clearing_account = uuidv7()")
                        .state("23001"),
                Case.violates("reconciliation.participants.participants_keep", "a participant nothing names deleted")
                        .sql("INSERT INTO identity.organizations (id, name) VALUES (" + NEW_ORGANIZATION
                                + ", 'Organization of a deleted participant')")
                        .copy(
                                "reconciliation.participants",
                                PARTICIPANT,
                                "organization_id",
                                NEW_ORGANIZATION,
                                "participant_id",
                                "'099999'")
                        .delete("reconciliation.participants", "organization_id = " + NEW_ORGANIZATION)
                        .state("23001"),
                Case.violates("reconciliation.participants.participants_no_truncate", "the participants truncated")
                        .truncate("reconciliation.participants")
                        .saying("reconciliation.participants is never truncated")
                        .state("23001"),
                Case.violates("reconciliation.files.files_fingerprint", "content that is not its hash's")
                        .update("reconciliation.files", FILE, "content = content || '\\x0a'::bytea"),
                Case.violates("reconciliation.files.files_readable", "a file in dollars")
                        .update("reconciliation.files", FILE, "currency = 'USD'"),
                Case.violates("reconciliation.files.files_readable", "lines that are not its credits and debits")
                        .update("reconciliation.files", FILE, "line_count = line_count + 1"),
                Case.violates("reconciliation.files.files_readable", "a closing balance that does not follow")
                        .update("reconciliation.files", FILE, "closing_balance = closing_balance + 1"),
                Case.violates("reconciliation.files.files_readable", "a period that ends as it starts")
                        .update("reconciliation.files", FILE, "period_to = period_from"),
                Case.violates("reconciliation.files.files_readable", "a file of number zero")
                        .update("reconciliation.files", FILE, "sequence = 0"),
                Case.violates("reconciliation.files.files_readable", "a validated file with no currency")
                        .copy("reconciliation.files", FILE, plus(AS_VALIDATED, "currency", "NULL")),
                Case.violates("reconciliation.files.files_readable", "a validated file with no number")
                        .copy("reconciliation.files", FILE, plus(AS_VALIDATED, "sequence", "NULL")),
                Case.accepts("reconciliation.files.files_readable", "a rejected file with nothing readable")
                        .copy(
                                "reconciliation.files",
                                FILE,
                                plus(
                                        AS_REJECTED,
                                        "sequence",
                                        "NULL",
                                        "settlement_date",
                                        "NULL",
                                        "period_from",
                                        "NULL",
                                        "period_to",
                                        "NULL",
                                        "currency",
                                        "NULL",
                                        "opening_balance",
                                        "NULL",
                                        "closing_balance",
                                        "NULL",
                                        "line_count",
                                        "NULL",
                                        "credit_count",
                                        "NULL",
                                        "credit_sum",
                                        "NULL",
                                        "debit_count",
                                        "NULL",
                                        "debit_sum",
                                        "NULL")),
                Case.violates("reconciliation.files.files_received_at_is_id_time", "a reception moved")
                        .update("reconciliation.files", FILE, "received_at = received_at + interval '1 second'"),
                Case.violates(
                                "reconciliation.files.files_received_at_is_id_time",
                                "an identifier that holds no instant")
                        .copy("reconciliation.files", FILE, "id", VERSION_4),
                Case.violates("reconciliation.files.files_reconciled", "reconciled with no photo")
                        .update("reconciliation.files", FILE, "ledger_balance = NULL"),
                Case.violates("reconciliation.files.files_reconciled", "validated with the photo of a reconciliation")
                        .update("reconciliation.files", FILE, "status = 'validated'"),
                Case.violates("reconciliation.files.files_reconciled", "a validated file with part of a photo")
                        .copy("reconciliation.files", FILE, plus(AS_VALIDATED, "reconciled_at", "received_at")),
                Case.violates("reconciliation.files.files_rejection", "a reconciled file with a rejection reason")
                        .update("reconciliation.files", FILE, "rejection_reason = 'synthetic rejection'"),
                Case.violates("reconciliation.files.files_rejection", "a file rejected with no reason")
                        .update(
                                "reconciliation.files",
                                FILE,
                                "status = 'rejected', validated_at = NULL, " + PHOTO_CLEARED),
                Case.violates("reconciliation.files.files_status_known", "an unknown status")
                        .update("reconciliation.files", FILE, "status = 'bogus', " + PHOTO_CLEARED),
                Case.violates("reconciliation.files.files_validated", "reconciled with no instant of validation")
                        .update("reconciliation.files", FILE, "validated_at = NULL"),
                Case.violates("reconciliation.files.files_message_unique", "the same message twice")
                        .copy("reconciliation.files", FILE, "id", "pg_temp.id_like(id)"),
                Case.violates("reconciliation.files.files_sequence_once", "two files of one number")
                        .copy(
                                "reconciliation.files",
                                FILE,
                                "id",
                                "pg_temp.id_like(id)",
                                "message_id",
                                "message_id || '-2'"),
                Case.accepts("reconciliation.files.files_sequence_once", "a rejected file of a number already taken")
                        .copy("reconciliation.files", FILE, AS_REJECTED),
                Case.violates("reconciliation.files.files_keep", "a file's rail identifier changed")
                        .update("reconciliation.files", FILE, "rail_file_id = rail_file_id || '-x'")
                        .state("23001"),
                Case.violates("reconciliation.files.files_keep", "a file nothing names deleted")
                        .copy("reconciliation.files", FILE, AS_REJECTED)
                        .delete("reconciliation.files", REJECTED_FILE)
                        .state("23001"),
                Case.violates("reconciliation.files.files_move_once", "a waiting file reconciled without validation")
                        .copy("reconciliation.files", FILE, AS_WAITING)
                        .update("reconciliation.files", WAITING, RECONCILED)
                        .state("23001"),
                Case.violates("reconciliation.files.files_move_once", "a validated file rejected")
                        .copy("reconciliation.files", FILE, AS_VALIDATED)
                        .update(
                                "reconciliation.files",
                                VALIDATED,
                                "status = 'rejected', rejection_reason = 'synthetic rejection', validated_at = NULL")
                        .state("23001"),
                Case.violates("reconciliation.files.files_move_once", "a reconciled file made validated again")
                        .update("reconciliation.files", FILE, "status = 'validated', " + PHOTO_CLEARED)
                        .state("23001"),
                Case.violates("reconciliation.files.files_move_once", "a rejected file validated")
                        .copy("reconciliation.files", FILE, plus(AS_REJECTED, "sequence", "2"))
                        .update("reconciliation.files", REJECTED_FILE, VALIDATING + ", rejection_reason = NULL")
                        .state("23001"),
                Case.accepts("reconciliation.files.files_move_once", "a waiting file validated")
                        .copy("reconciliation.files", FILE, AS_WAITING)
                        .update("reconciliation.files", WAITING, VALIDATING),
                Case.violates("reconciliation.files.files_set_once", "a reconciled file's balance rewritten")
                        .update("reconciliation.files", FILE, "ledger_balance = ledger_balance + 1")
                        .saying("ledger_balance is set once and never changes")
                        .state("23001"),
                Case.accepts("reconciliation.files.files_set_once", "the photo taken as a file is reconciled")
                        .copy("reconciliation.files", FILE, AS_VALIDATED)
                        .update("reconciliation.files", VALIDATED, RECONCILED),
                Case.violates("reconciliation.files.files_no_truncate", "the files truncated")
                        .truncate("reconciliation.files")
                        .saying("reconciliation.files is never truncated")
                        .state("23001"),
                Case.violates("reconciliation.receipts.receipts_file", "a stored file's receipt with no file")
                        .update("reconciliation.receipts", RECEIPT, "file_id = NULL"),
                Case.violates("reconciliation.receipts.receipts_file", "a conflict that names a file")
                        .update("reconciliation.receipts", RECEIPT, "outcome = 'conflict'"),
                Case.accepts("reconciliation.receipts.receipts_file", "a conflict with no file, as the next entry")
                        .copy(
                                "reconciliation.receipts",
                                RECEIPT,
                                "id",
                                "uuidv7()",
                                "mailbox_sequence",
                                "mailbox_sequence + 1",
                                "outcome",
                                "'conflict'",
                                "file_id",
                                "NULL"),
                Case.violates("reconciliation.receipts.receipts_outcome_known", "an unknown outcome")
                        .update("reconciliation.receipts", RECEIPT, "outcome = 'bogus', file_id = NULL"),
                Case.violates("reconciliation.receipts.receipts_sequence_unique", "one mailbox entry taken twice")
                        .copy("reconciliation.receipts", RECEIPT, "id", "uuidv7()"),
                Case.violates("reconciliation.receipts.receipts_keep", "a receipt's detail changed")
                        .update("reconciliation.receipts", RECEIPT, "detail = 'changed'")
                        .state("23001"),
                Case.violates("reconciliation.receipts.receipts_keep", "a receipt deleted")
                        .delete("reconciliation.receipts", RECEIPT)
                        .state("23001"),
                Case.violates("reconciliation.receipts.receipts_no_truncate", "the receipts truncated")
                        .truncate("reconciliation.receipts")
                        .saying("reconciliation.receipts is never truncated")
                        .state("23001"),
                Case.violates("reconciliation.file_lines.file_lines_amount_range", "a line of zero")
                        .update("reconciliation.file_lines", FILE_LINE, "amount = 0"),
                Case.violates("reconciliation.file_lines.file_lines_amount_range", "a line above the largest amount")
                        .update("reconciliation.file_lines", FILE_LINE, "amount = 1000000000000000"),
                Case.accepts("reconciliation.file_lines.file_lines_amount_range", "the smallest and largest amounts")
                        .copy("reconciliation.file_lines", FILE_LINE, "line_no", "9", "amount", "1")
                        .copy("reconciliation.file_lines", FILE_LINE, "line_no", "10", "amount", "999999999999999"),
                Case.violates("reconciliation.file_lines.file_lines_direction_known", "an unknown direction")
                        .update("reconciliation.file_lines", FILE_LINE, "direction = 'bogus'"),
                Case.violates("reconciliation.file_lines.file_lines_kind_known", "an unknown kind")
                        .update("reconciliation.file_lines", FILE_LINE, "kind = 'bogus'"),
                Case.violates("reconciliation.file_lines.file_lines_number", "a line numbered zero")
                        .copy("reconciliation.file_lines", FILE_LINE, "line_no", "0"),
                Case.violates("reconciliation.file_lines.file_lines_keep", "a line's reference changed")
                        .update("reconciliation.file_lines", FILE_LINE, "reference = reference || 'x'")
                        .state("23001"),
                Case.violates("reconciliation.file_lines.file_lines_keep", "a line nothing names deleted")
                        .copy("reconciliation.file_lines", FILE_LINE, "line_no", "9")
                        .delete("reconciliation.file_lines", "organization_id = ${org} AND line_no = 9")
                        .state("23001"),
                Case.violates("reconciliation.file_lines.file_lines_no_truncate", "the file lines truncated")
                        .truncate("reconciliation.file_lines")
                        .saying("reconciliation.file_lines is never truncated")
                        .state("23001"),
                Case.violates("reconciliation.ledger_lines.ledger_lines_amount_range", "a line of zero")
                        .update("reconciliation.ledger_lines", LEDGER_LINE, "amount = 0"),
                Case.accepts(
                                "reconciliation.ledger_lines.ledger_lines_amount_range",
                                "the largest amount, as a new line")
                        .copy("reconciliation.ledger_lines", LEDGER_LINE, "line_no", "99", "amount", "999999999999999"),
                Case.violates(
                                "reconciliation.ledger_lines.ledger_lines_origin_complete",
                                "an origin with no identifier")
                        .update("reconciliation.ledger_lines", LEDGER_LINE, "origin_id = NULL"),
                Case.accepts(
                                "reconciliation.ledger_lines.ledger_lines_origin_complete",
                                "a manual entry's line, with no origin and no reference")
                        .copy(
                                "reconciliation.ledger_lines",
                                LEDGER_LINE,
                                "entry_id",
                                "uuidv7()",
                                "entry_kind",
                                "'manual'",
                                "origin_type",
                                "NULL",
                                "origin_id",
                                "NULL",
                                "reference",
                                "NULL"),
                Case.violates("reconciliation.ledger_lines.ledger_lines_side_known", "an unknown side")
                        .update("reconciliation.ledger_lines", LEDGER_LINE, "side = 'bogus'"),
                Case.violates("reconciliation.ledger_lines.ledger_lines_keep", "a line's reference changed")
                        .update("reconciliation.ledger_lines", LEDGER_LINE, "reference = 'changed'")
                        .state("23001"),
                Case.violates("reconciliation.ledger_lines.ledger_lines_keep", "a line nothing names deleted")
                        .copy("reconciliation.ledger_lines", LEDGER_LINE, "line_no", "99")
                        .delete("reconciliation.ledger_lines", LEDGER_LINE + " AND line_no = 99")
                        .state("23001"),
                Case.violates("reconciliation.ledger_lines.ledger_lines_no_truncate", "the ledger lines truncated")
                        .truncate("reconciliation.ledger_lines")
                        .saying("reconciliation.ledger_lines is never truncated")
                        .state("23001"),
                Case.violates(
                                "reconciliation.element_file_lines.element_file_lines_element_format",
                                "an element of no known form")
                        .update("reconciliation.element_file_lines", FILE_LINE, "element = 'reference:credit:X'"),
                Case.violates(
                                "reconciliation.element_file_lines.element_file_lines_element_format",
                                "a duplicate whose file is not an identifier")
                        .update(
                                "reconciliation.element_file_lines",
                                FILE_LINE,
                                "role = 'duplicate', element = 'dup:not-a-file:1'"),
                Case.accepts(
                                "reconciliation.element_file_lines.element_file_lines_element_format",
                                "a line the file repeats, as a duplicate")
                        .copy("reconciliation.file_lines", FILE_LINE, "line_no", "9")
                        .copy(
                                "reconciliation.element_file_lines",
                                FILE_LINE,
                                "line_no",
                                "9",
                                "role",
                                "'duplicate'",
                                "element",
                                "'dup:' || file_id || ':9'"),
                Case.violates(
                                "reconciliation.element_file_lines.element_file_lines_role_element",
                                "a duplicate with an operation's element")
                        .update("reconciliation.element_file_lines", FILE_LINE, "role = 'duplicate'"),
                Case.violates("reconciliation.element_file_lines.element_file_lines_role_known", "an unknown role")
                        .update("reconciliation.element_file_lines", FILE_LINE, "role = 'bogus'"),
                Case.violates(
                                "reconciliation.element_file_lines.element_file_lines_line_fk",
                                "an element of a line the file does not have")
                        .update("reconciliation.element_file_lines", FILE_LINE, "line_no = 999"),
                Case.violates(
                                "reconciliation.element_file_lines.element_file_lines_one_primary",
                                "two first lines of one element")
                        .copy("reconciliation.element_file_lines", FILE_LINE, "line_no", "999"),
                Case.violates("reconciliation.element_file_lines.element_file_lines_keep", "an attachment moved")
                        .update(
                                "reconciliation.element_file_lines",
                                FILE_LINE,
                                "attached_at = attached_at + interval '1 second'")
                        .state("23001"),
                Case.violates("reconciliation.element_file_lines.element_file_lines_keep", "an attachment deleted")
                        .delete("reconciliation.element_file_lines", FILE_LINE)
                        .state("23001"),
                Case.violates(
                                "reconciliation.element_file_lines.element_file_lines_no_truncate",
                                "the elements of the files' lines truncated")
                        .truncate("reconciliation.element_file_lines")
                        .saying("reconciliation.element_file_lines is never truncated")
                        .state("23001"),
                Case.violates(
                                "reconciliation.element_lines.element_lines_element_format",
                                "a ledger line in a file's duplicate form")
                        .update("reconciliation.element_lines", ELEMENT_LINE, "element = 'dup:' || entry_id || ':1'"),
                Case.violates(
                                "reconciliation.element_lines.element_lines_element_format",
                                "a line's element whose entry is not an identifier")
                        .update("reconciliation.element_lines", ELEMENT_LINE, "element = 'line:not-an-entry:1'"),
                Case.accepts(
                                "reconciliation.element_lines.element_lines_element_format",
                                "a line with no reference, as its own element")
                        .copy("reconciliation.ledger_lines", LEDGER_LINE, "line_no", "99", "reference", "NULL")
                        .copy(
                                "reconciliation.element_lines",
                                ELEMENT_LINE,
                                "line_no",
                                "99",
                                "element",
                                "'line:' || entry_id || ':99'"),
                Case.violates(
                                "reconciliation.element_lines.element_lines_line_fk",
                                "an element of a line the ledger does not have")
                        .update("reconciliation.element_lines", ELEMENT_LINE, "line_no = 99"),
                Case.violates("reconciliation.element_lines.element_lines_keep", "an attachment moved")
                        .update(
                                "reconciliation.element_lines",
                                ELEMENT_LINE,
                                "attached_at = attached_at + interval '1 second'")
                        .state("23001"),
                Case.violates("reconciliation.element_lines.element_lines_keep", "an attachment deleted")
                        .delete("reconciliation.element_lines", ELEMENT_LINE)
                        .state("23001"),
                Case.violates(
                                "reconciliation.element_lines.element_lines_no_truncate",
                                "the elements of the ledger's lines truncated")
                        .truncate("reconciliation.element_lines")
                        .saying("reconciliation.element_lines is never truncated")
                        .state("23001"),
                Case.violates("reconciliation.differences.differences_amount_range", "a difference of zero")
                        .update("reconciliation.differences", OPEN, "amount = 0"),
                Case.violates("reconciliation.differences.differences_amount_range", "below the most negative amount")
                        .update("reconciliation.differences", OPEN, "amount = -1000000000000000"),
                Case.accepts(
                                "reconciliation.differences.differences_amount_range",
                                "the most negative amount, as a new difference")
                        .copy("reconciliation.differences", OPEN, plus(NEW_DIFFERENCE, "amount", "-999999999999999")),
                Case.violates("reconciliation.differences.differences_cause_known", "an unknown cause")
                        .update("reconciliation.differences", OPEN, "cause = 'bogus'"),
                Case.violates("reconciliation.differences.differences_closed", "closed with no instant or way")
                        .update("reconciliation.differences", OPEN, "status = 'closed'"),
                Case.violates("reconciliation.differences.differences_closed", "open with a way of closing")
                        .update(
                                "reconciliation.differences",
                                OPEN,
                                "closed_at = opened_at + interval '1 second', closed_how = 'adjusted'"),
                Case.violates("reconciliation.differences.differences_closed", "born open with a way but no instant")
                        .copy("reconciliation.differences", OPEN, plus(NEW_DIFFERENCE, "closed_how", "'adjusted'")),
                Case.violates("reconciliation.differences.differences_closed", "born open with an instant but no way")
                        .copy(
                                "reconciliation.differences",
                                OPEN,
                                plus(NEW_DIFFERENCE, "closed_at", "opened_at + interval '1 second'")),
                Case.violates("reconciliation.differences.differences_closed_how_known", "closed in an unknown way")
                        .update("reconciliation.differences", OPEN, CLOSING + "closed_how = 'bogus'"),
                Case.violates("reconciliation.differences.differences_in_order", "closed before it opened")
                        .update(
                                "reconciliation.differences",
                                OPEN,
                                "status = 'closed', closed_how = 'adjusted', "
                                        + "closed_at = opened_at - interval '1 second'"),
                Case.violates("reconciliation.differences.differences_late_by", "closed late with no delay")
                        .update("reconciliation.differences", OPEN, CLOSING + "closed_how = 'late'"),
                Case.violates("reconciliation.differences.differences_late_by", "a negative delay")
                        .update("reconciliation.differences", OPEN, CLOSING + "closed_how = 'late', late_by_ms = -1"),
                Case.violates("reconciliation.differences.differences_late_by", "adjusted with a delay")
                        .update(
                                "reconciliation.differences",
                                OPEN,
                                CLOSING + "closed_how = 'adjusted', late_by_ms = 5"),
                Case.violates("reconciliation.differences.differences_late_by", "an open difference born with a delay")
                        .copy("reconciliation.differences", OPEN, plus(NEW_DIFFERENCE, "late_by_ms", "5")),
                Case.accepts("reconciliation.differences.differences_late_by", "closed late, with no delay at all")
                        .update("reconciliation.differences", OPEN, CLOSING + "closed_how = 'late', late_by_ms = 0"),
                Case.violates("reconciliation.differences.differences_late_cause", "a cause on a difference not late")
                        .update("reconciliation.differences", OPEN, "cause = 'rail'"),
                Case.violates("reconciliation.differences.differences_late_cause", "a late difference with no cause")
                        .update("reconciliation.differences", OPEN, "type = 'late'"),
                Case.violates("reconciliation.differences.differences_line_whole", "a file named without its line")
                        .copy("reconciliation.differences", OPEN, plus(NEW_DIFFERENCE, "line_no", "NULL")),
                Case.violates("reconciliation.differences.differences_line_whole", "a line named without its file")
                        .copy("reconciliation.differences", OPEN, plus(NEW_DIFFERENCE, "line_file_id", "NULL")),
                Case.violates("reconciliation.differences.differences_opened_at_is_id_time", "an opening moved")
                        .update("reconciliation.differences", OPEN, "opened_at = opened_at + interval '1 second'"),
                Case.violates(
                                "reconciliation.differences.differences_opened_at_is_id_time",
                                "an identifier that holds no instant")
                        .copy("reconciliation.differences", OPEN, "id", VERSION_4),
                Case.violates("reconciliation.differences.differences_status_known", "an unknown status")
                        .update("reconciliation.differences", OPEN, "status = 'bogus'"),
                Case.violates("reconciliation.differences.differences_type_known", "an unknown type")
                        .update("reconciliation.differences", OPEN, "type = 'bogus'"),
                Case.violates("reconciliation.differences.differences_undo", "a difference not late that undoes one")
                        .update("reconciliation.differences", OPEN, "undoes_id = " + CLOSED_ID),
                Case.accepts("reconciliation.differences.differences_undo", "a late difference that undoes another")
                        .copy(
                                "reconciliation.differences",
                                OPEN,
                                plus(NEW_DIFFERENCE, "type", "'late'", "cause", "'rail'", "undoes_id", CLOSED_ID)),
                Case.violates("reconciliation.differences.differences_line_fk", "a line the file does not have")
                        .update("reconciliation.differences", OPEN, "line_no = 999"),
                Case.violates("reconciliation.differences.differences_one_open", "two open differences of one element")
                        .copy("reconciliation.differences", OPEN, "id", "pg_temp.id_like(id)"),
                Case.accepts(
                                "reconciliation.differences.differences_one_open",
                                "a new open difference of an element whose difference closed")
                        .copy(
                                "reconciliation.differences",
                                CLOSED,
                                "id",
                                "pg_temp.id_like(id)",
                                "status",
                                "'open'",
                                "closed_at",
                                "NULL",
                                "closed_how",
                                "NULL"),
                Case.violates("reconciliation.differences.differences_close_once", "a difference born closed")
                        .copy("reconciliation.differences", CLOSED, "id", "pg_temp.id_like(id)")
                        .state("23001"),
                Case.violates("reconciliation.differences.differences_close_once", "a closed difference opened again")
                        .update(
                                "reconciliation.differences",
                                CLOSED,
                                "status = 'open', closed_at = NULL, closed_how = NULL")
                        .state("23001"),
                Case.violates("reconciliation.differences.differences_close_once", "a closed difference closed again")
                        .update("reconciliation.differences", CLOSED, "closed_at = closed_at + interval '1 second'")
                        .state("23001"),
                Case.violates(
                                "reconciliation.differences.differences_close_once",
                                "an open difference changed without closing")
                        .update("reconciliation.differences", OPEN, "due_at = due_at + interval '1 minute'")
                        .state("23001"),
                Case.violates("reconciliation.differences.differences_keep", "a difference closed with another amount")
                        .update(
                                "reconciliation.differences",
                                OPEN,
                                CLOSING + "closed_how = 'adjusted', amount = amount + 1")
                        .state("23001"),
                Case.violates("reconciliation.differences.differences_keep", "a difference nothing names deleted")
                        .copy("reconciliation.differences", OPEN, NEW_DIFFERENCE)
                        .delete("reconciliation.differences", SECOND_OPEN)
                        .state("23001"),
                Case.violates("reconciliation.differences.differences_no_truncate", "the differences truncated")
                        .truncate("reconciliation.differences")
                        .saying("reconciliation.differences is never truncated")
                        .state("23001"),
                Case.violates(
                                "reconciliation.difference_ledger_lines.difference_ledger_lines_line_fk",
                                "a ledger line the ledger does not have")
                        .update("reconciliation.difference_ledger_lines", DIFFERENCE_LINE, "line_no = 99"),
                Case.violates(
                                "reconciliation.difference_ledger_lines.difference_ledger_lines_keep",
                                "a ledger line moved to another difference")
                        .update(
                                "reconciliation.difference_ledger_lines",
                                DIFFERENCE_LINE,
                                "difference_id = ${difference}")
                        .state("23001"),
                Case.violates(
                                "reconciliation.difference_ledger_lines.difference_ledger_lines_keep",
                                "a ledger line of a difference deleted")
                        .delete("reconciliation.difference_ledger_lines", DIFFERENCE_LINE)
                        .state("23001"),
                Case.violates(
                                "reconciliation.difference_ledger_lines.difference_ledger_lines_no_truncate",
                                "the ledger lines of the differences truncated")
                        .truncate("reconciliation.difference_ledger_lines")
                        .saying("reconciliation.difference_ledger_lines is never truncated")
                        .state("23001"),
                Case.violates("reconciliation.resolutions.resolutions_accounts", "debit and credit on one account")
                        .update("reconciliation.resolutions", PENDING, "debit_account = credit_account"),
                Case.violates("reconciliation.resolutions.resolutions_amount", "an adjustment of zero")
                        .update("reconciliation.resolutions", PENDING, "amount = 0, effect = 0"),
                Case.violates("reconciliation.resolutions.resolutions_amount", "an amount other than its effect's")
                        .update("reconciliation.resolutions", PENDING, "amount = amount + 1"),
                Case.accepts(
                                "reconciliation.resolutions.resolutions_amount",
                                "the largest amount, as a new proposal of another difference")
                        .copy(
                                "reconciliation.resolutions",
                                PENDING,
                                "id",
                                "pg_temp.id_like(id)",
                                "difference_id",
                                CLOSED_ID,
                                "amount",
                                "999999999999999",
                                "effect",
                                "-999999999999999"),
                Case.violates("reconciliation.resolutions.resolutions_cancel_reason_known", "an unknown cancel reason")
                        .update("reconciliation.resolutions", PENDING, "cancel_reason = 'bogus'"),
                Case.violates("reconciliation.resolutions.resolutions_cancelled_by_system", "cancelled with no reason")
                        .update(
                                "reconciliation.resolutions",
                                PENDING,
                                "status = 'cancelled', " + DECIDING
                                        + ", decided_by = '00000000-0000-0000-0000-000000000000'"),
                Case.violates("reconciliation.resolutions.resolutions_cancelled_by_system", "cancelled by a person")
                        .update(
                                "reconciliation.resolutions",
                                PENDING,
                                "status = 'cancelled', cancel_reason = 'late', " + DECIDING
                                        + ", decided_by = proposed_by"),
                Case.violates(
                                "reconciliation.resolutions.resolutions_cancelled_by_system",
                                "a cancellation with no one who cancelled it")
                        .update(
                                "reconciliation.resolutions",
                                PENDING,
                                "status = 'cancelled', cancel_reason = 'late', " + DECIDING),
                Case.violates("reconciliation.resolutions.resolutions_decided", "pending with an instant of decision")
                        .update("reconciliation.resolutions", PENDING, DECIDING),
                Case.violates("reconciliation.resolutions.resolutions_decided", "rejected with no one and no instant")
                        .update("reconciliation.resolutions", REJECTED, "decided_by = NULL, decided_at = NULL"),
                Case.violates(
                                "reconciliation.resolutions.resolutions_decided",
                                "an approval with no one who approved it")
                        .update(
                                "reconciliation.resolutions",
                                PENDING,
                                "status = 'approved', " + DECIDING
                                        + ", entry_id = uuidv7(), entry_recorded_at = proposed_at"),
                Case.violates(
                                "reconciliation.resolutions.resolutions_decided",
                                "a rejection with no one who rejected it")
                        .update(
                                "reconciliation.resolutions",
                                PENDING,
                                "status = 'rejected', " + DECIDING + ", decision_note = 'Not this way'"),
                Case.violates(
                                "reconciliation.resolutions.resolutions_decided",
                                "a withdrawal with no one who withdrew it")
                        .update("reconciliation.resolutions", PENDING, "status = 'withdrawn', " + DECIDING),
                Case.violates("reconciliation.resolutions.resolutions_decision_note", "an empty decision note")
                        .update("reconciliation.resolutions", REJECTED, "decision_note = ''"),
                Case.violates("reconciliation.resolutions.resolutions_decision_note", "a note of 501 characters")
                        .update("reconciliation.resolutions", REJECTED, "decision_note = repeat('n', 501)"),
                Case.violates("reconciliation.resolutions.resolutions_decision_note", "a note with spaces around it")
                        .update("reconciliation.resolutions", REJECTED, "decision_note = ' ' || decision_note"),
                Case.accepts(
                                "reconciliation.resolutions.resolutions_decision_note",
                                "a proposal rejected by another member with a note of 500 characters")
                        .update(
                                "reconciliation.resolutions",
                                PENDING,
                                "status = 'rejected', " + DECIDING + ", decided_by = " + ANOTHER_MEMBER
                                        + ", decision_note = repeat('n', 500)"),
                Case.violates("reconciliation.resolutions.resolutions_entry", "approved with no instant of its entry")
                        .update("reconciliation.resolutions", APPROVED, "entry_recorded_at = NULL"),
                Case.violates("reconciliation.resolutions.resolutions_entry", "a rejected proposal with an entry")
                        .update(
                                "reconciliation.resolutions",
                                REJECTED,
                                "entry_id = uuidv7(), entry_recorded_at = decided_at"),
                Case.violates("reconciliation.resolutions.resolutions_entry", "a pending proposal that names an entry")
                        .update("reconciliation.resolutions", PENDING, "entry_id = uuidv7()"),
                Case.violates("reconciliation.resolutions.resolutions_in_order", "decided before it was proposed")
                        .update(
                                "reconciliation.resolutions",
                                REJECTED,
                                "decided_at = proposed_at - interval '1 second'"),
                Case.violates("reconciliation.resolutions.resolutions_proposal_note", "an empty proposal note")
                        .update("reconciliation.resolutions", PENDING, "proposal_note = ''"),
                Case.violates("reconciliation.resolutions.resolutions_proposal_note", "a note of 501 characters")
                        .update("reconciliation.resolutions", PENDING, "proposal_note = repeat('p', 501)"),
                Case.violates("reconciliation.resolutions.resolutions_proposal_note", "a note with spaces around it")
                        .update("reconciliation.resolutions", PENDING, "proposal_note = proposal_note || ' '"),
                Case.accepts(
                                "reconciliation.resolutions.resolutions_proposal_note",
                                "a note of 500 characters, as a new proposal of another difference")
                        .copy(
                                "reconciliation.resolutions",
                                PENDING,
                                "id",
                                "pg_temp.id_like(id)",
                                "difference_id",
                                CLOSED_ID,
                                "proposal_note",
                                "repeat('p', 500)"),
                Case.violates("reconciliation.resolutions.resolutions_proposed_at_is_id_time", "a proposal moved")
                        .update(
                                "reconciliation.resolutions",
                                PENDING,
                                "proposed_at = proposed_at - interval '1 second'"),
                Case.violates(
                                "reconciliation.resolutions.resolutions_proposed_at_is_id_time",
                                "an identifier that holds no instant")
                        .copy("reconciliation.resolutions", PENDING, "id", VERSION_4),
                Case.violates("reconciliation.resolutions.resolutions_rejection_note", "rejected with no note")
                        .update("reconciliation.resolutions", REJECTED, "decision_note = NULL"),
                Case.violates("reconciliation.resolutions.resolutions_status_known", "an unknown status")
                        .update("reconciliation.resolutions", REJECTED, "status = 'bogus'"),
                Case.violates("reconciliation.resolutions.resolutions_two_people", "approved by whoever proposed it")
                        .update(
                                "reconciliation.resolutions",
                                PENDING,
                                "status = 'approved', " + DECIDING
                                        + ", decided_by = proposed_by, entry_id = uuidv7(), entry_recorded_at = proposed_at"),
                Case.violates("reconciliation.resolutions.resolutions_two_people", "rejected by whoever proposed it")
                        .update(
                                "reconciliation.resolutions",
                                PENDING,
                                "status = 'rejected', " + DECIDING
                                        + ", decided_by = proposed_by, decision_note = 'Not this way'"),
                Case.violates("reconciliation.resolutions.resolutions_two_people", "an approval given to its proposer")
                        .update("reconciliation.resolutions", APPROVED, "decided_by = proposed_by"),
                Case.violates(
                                "reconciliation.resolutions.resolutions_withdrawn_by_proposer",
                                "withdrawn by someone who did not propose it")
                        .update(
                                "reconciliation.resolutions",
                                PENDING,
                                "status = 'withdrawn', " + DECIDING + ", decided_by = " + ANOTHER_MEMBER),
                Case.accepts(
                                "reconciliation.resolutions.resolutions_withdrawn_by_proposer",
                                "withdrawn by whoever proposed it")
                        .update(
                                "reconciliation.resolutions",
                                PENDING,
                                "status = 'withdrawn', " + DECIDING + ", decided_by = proposed_by"),
                Case.violates("reconciliation.resolutions.resolutions_entry_unique", "one entry for two resolutions")
                        .copy("reconciliation.resolutions", APPROVED, "id", "pg_temp.id_like(id)"),
                Case.violates("reconciliation.resolutions.resolutions_one_pending", "two pending proposals at once")
                        .copy("reconciliation.resolutions", PENDING, "id", "pg_temp.id_like(id)"),
                Case.violates("reconciliation.resolutions.resolutions_one_approved", "two approvals of one difference")
                        .copy(
                                "reconciliation.resolutions",
                                APPROVED,
                                "id",
                                "pg_temp.id_like(id)",
                                "entry_id",
                                "uuidv7()"),
                Case.violates("reconciliation.resolutions.resolutions_entry_fk", "an approval naming a manual entry")
                        .update("reconciliation.resolutions", APPROVED, "entry_id = ${manualEntry}"),
                Case.violates("reconciliation.resolutions.resolutions_entry_fk", "an approval of an unrecorded entry")
                        .update(
                                "reconciliation.resolutions",
                                PENDING,
                                "status = 'approved', " + DECIDING
                                        + ", decided_by = " + ANOTHER_MEMBER
                                        + ", entry_id = uuidv7(), entry_recorded_at = proposed_at"),
                Case.violates("reconciliation.resolutions.resolutions_decide_once", "a resolution born rejected")
                        .copy("reconciliation.resolutions", REJECTED, "id", "pg_temp.id_like(id)")
                        .state("23001"),
                Case.violates("reconciliation.resolutions.resolutions_decide_once", "a rejection withdrawn afterwards")
                        .update(
                                "reconciliation.resolutions",
                                REJECTED,
                                "status = 'withdrawn', decided_by = proposed_by")
                        .state("23001"),
                Case.violates("reconciliation.resolutions.resolutions_decide_once", "an approval made pending again")
                        .update(
                                "reconciliation.resolutions",
                                APPROVED,
                                "status = 'pending', decided_by = NULL, "
                                        + "decided_at = NULL, decision_note = NULL, entry_id = NULL, entry_recorded_at = NULL")
                        .state("23001"),
                Case.violates(
                                "reconciliation.resolutions.resolutions_decide_once",
                                "a pending proposal changed without a decision")
                        .update("reconciliation.resolutions", PENDING, "proposal_note = 'Changed note'")
                        .state("23001"),
                Case.violates("reconciliation.resolutions.resolutions_keep", "a withdrawal that rewrites the proposal")
                        .update(
                                "reconciliation.resolutions",
                                PENDING,
                                "status = 'withdrawn', " + DECIDING
                                        + ", decided_by = proposed_by, proposal_note = 'Changed note'")
                        .state("23001"),
                Case.violates("reconciliation.resolutions.resolutions_keep", "a proposal nothing names deleted")
                        .copy(
                                "reconciliation.resolutions",
                                PENDING,
                                "id",
                                "pg_temp.id_like(id)",
                                "difference_id",
                                CLOSED_ID)
                        .delete("reconciliation.resolutions", SECOND_PENDING)
                        .state("23001"),
                Case.violates("reconciliation.resolutions.resolutions_no_truncate", "the resolutions truncated")
                        .truncate("reconciliation.resolutions")
                        .saying("reconciliation.resolutions is never truncated")
                        .state("23001"),
                Case.violates("reconciliation.difference_events.difference_events_at_is_id_time", "an event moved")
                        .update("reconciliation.difference_events", EVENT, "at = at + interval '1 second'"),
                Case.violates(
                                "reconciliation.difference_events.difference_events_at_is_id_time",
                                "an identifier that holds no instant")
                        .copy("reconciliation.difference_events", EVENT, "id", VERSION_4),
                Case.violates("reconciliation.difference_events.difference_events_what_known", "an unknown event")
                        .update("reconciliation.difference_events", EVENT, "what = 'bogus'"),
                Case.violates("reconciliation.difference_events.difference_events_keep", "an event's detail changed")
                        .update("reconciliation.difference_events", EVENT, "detail = 'changed'")
                        .state("23001"),
                Case.violates("reconciliation.difference_events.difference_events_keep", "an event deleted")
                        .delete("reconciliation.difference_events", EVENT)
                        .state("23001"),
                Case.violates(
                                "reconciliation.difference_events.difference_events_no_truncate",
                                "the history of the differences truncated")
                        .truncate("reconciliation.difference_events")
                        .saying("reconciliation.difference_events is never truncated")
                        .state("23001"));
    }
}
