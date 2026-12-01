package com.iamcesarcuellar.ledger.tests.guarantees;

import java.util.List;

/** The guarantees of the ledger schema: balances and deltas, entries and lines, holds, movements and seals. */
final class LedgerCases {

    private static final String DELTA = "entry_id = ${manualEntry} AND line_no = 1";
    private static final String SECOND_DELTA = "entry_id = ${manualEntry} AND line_no = 2";
    /** The balance the manual entry's first delta moves, an account that may go negative. */
    private static final String DELTA_BALANCE =
            "account_id = (SELECT account_id FROM ledger.balance_deltas WHERE " + DELTA + ")";
    /** Folded totals that leave exactly room for one more copy of that delta, on each side, after what is pending. */
    private static final String ROOM = "9007199254740991 - (SELECT amount FROM ledger.balance_deltas WHERE " + DELTA
            + ") - (SELECT coalesce(sum(p.amount), 0) FROM ledger.balance_deltas p "
            + "WHERE p.account_id = ledger.balances.account_id AND p.side = '%s')";

    private static final String WALLET_BALANCE = "organization_id = ${org} AND account_origin = 'wallet'";
    private static final String SYSTEM_BALANCE =
            "organization_id = ${org} AND account_origin = 'system' " + "AND currency = 'COP'";
    private static final String NEW_ACCOUNT = "'019b0000-0000-7000-8000-0000000acc02'";
    private static final String MANUAL = "id = ${manualEntry}";
    private static final String REVERSAL = "id = ${reversalEntry}";
    private static final String HOLD_CAPTURE = "organization_id = ${org} AND kind = 'hold_capture'";
    private static final String INCOMING_PAYMENT = "organization_id = ${org} AND kind = 'incoming_payment'";
    private static final String PAYMENT_RETURN = "organization_id = ${org} AND kind = 'payment_return'";
    private static final String PAYOUT_REQUEST = "organization_id = ${org} AND kind = 'payout_request'";
    private static final String ADJUSTMENT = "organization_id = ${org} AND kind = 'reconciliation_adjustment'";
    private static final String FIRST_LINE = "entry_id = ${manualEntry} AND line_no = 1";
    private static final String SECOND_LINE = "entry_id = ${manualEntry} AND line_no = 2";
    private static final String REVERSAL_FIRST_LINE = "entry_id = ${reversalEntry} AND line_no = 1";
    private static final String REVERSAL_SECOND_LINE = "entry_id = ${reversalEntry} AND line_no = 2";
    /** An entry of the case's own (its lines copied in by the case), recorded at its identifier's instant. */
    private static final String NEW_ENTRY = "'019b0000-0000-7000-8000-00000000e001'";

    private static final String NEW_ENTRY_TIME = "uuid_extract_timestamp(" + NEW_ENTRY + ")";
    /** An identifier of version 4, which carries no instant. */
    private static final String VERSION_4 = "'6f1c2a3b-4d5e-4f60-8a7b-9c0d1e2f3a4b'";

    private static final String ACTIVE = "id = ${activeHold}";
    private static final String CAPTURED = "id = ${capturedHold}";
    private static final String RELEASED = "id = ${releasedHold}";
    private static final String EXPIRED = "id = ${expiredHold}";
    private static final String PAYOUT_BANK = "(SELECT id FROM accounts.accounts WHERE organization_id = ${org} "
            + "AND purpose = 'payout_bank' AND currency = 'COP')";
    /** A hold of the case's own, placed at its identifier's instant, and its capture a second later. */
    private static final String NEW_HOLD = "'019b0000-0000-7000-8000-0000000b0001'";

    private static final String NEW_HOLD_TIME = "uuid_extract_timestamp(" + NEW_HOLD + ")";
    private static final String NEW_CAPTURE = "'019b0000-03e8-7000-8000-00000000e002'";
    private static final String NEW_CAPTURE_TIME = "uuid_extract_timestamp(" + NEW_CAPTURE + ")";
    private static final String CAPTURE_OF_HOLD =
            "(SELECT capture_entry_id FROM ledger.holds " + "WHERE id = ${capturedHold})";
    private static final String CAPTURED_AMOUNT =
            "(SELECT captured_amount FROM ledger.holds " + "WHERE id = ${capturedHold})";
    /** The lines of the captured hold's capture, copied into the case's own capture. */
    private static final String NEW_CAPTURE_LINES = "INSERT INTO ledger.entry_lines (entry_id, line_no, "
            + "organization_id, line_count, account_id, currency, side, amount) SELECT " + NEW_CAPTURE
            + ", line_no, organization_id, line_count, account_id, currency, side, amount FROM ledger.entry_lines "
            + "WHERE entry_id = " + CAPTURE_OF_HOLD;

    private static final String MOVEMENT = "organization_id = ${org} AND origin_type IS NULL";
    private static final String PROJECTION = "name = 'movements'";
    private static final String CHAIN = "organization_id = ${org}";
    private static final String SEAL = "organization_id = ${org} AND number = 1";
    private static final String TOTAL = "organization_id = ${org} AND seal_number = 1";
    private static final String SEALED = "entry_id = ${manualEntry}";
    private static final String DIGEST = "sha256('synthetic entry'::bytea)";
    /** Seal 2 of the scenario's organization, chained to seal 1, holding the case's own entry alone. */
    private static final String[] SECOND_SEAL = {
        "number",
        "2",
        "previous_number",
        "1",
        "previous_sha256",
        "chain_sha256",
        "chain_sha256",
        "sha256(chain_sha256)",
        "entry_count",
        "1",
        "line_count",
        "2",
        "first_entry_id",
        NEW_ENTRY,
        "last_entry_id",
        NEW_ENTRY,
        "entry_ids",
        "ARRAY[" + NEW_ENTRY + "]::uuid[]",
        "entry_digests",
        DIGEST,
        "entries_sha256",
        "sha256(" + DIGEST + ")"
    };

    private static final String MANUAL_DEBITS =
            "(SELECT sum(amount) FROM ledger.entry_lines " + "WHERE entry_id = ${manualEntry} AND side = 'debit')";
    private static final String MANUAL_CREDITS =
            "(SELECT sum(amount) FROM ledger.entry_lines " + "WHERE entry_id = ${manualEntry} AND side = 'credit')";

    private LedgerCases() {}

    static List<Case> cases() {
        return List.of(
                Case.violates("ledger.balance_deltas.balance_deltas_amount_range", "a delta of nothing")
                        .copy("ledger.balance_deltas", DELTA, "amount", "0"),
                Case.violates("ledger.balance_deltas.balance_deltas_amount_range", "a delta above an entry's limit")
                        .copy("ledger.balance_deltas", DELTA, "amount", "1000000000000000"),
                Case.accepts("ledger.balance_deltas.balance_deltas_amount_range", "deltas of 1 and 999999999999999")
                        .copy("ledger.entries", MANUAL, "id", NEW_ENTRY, "recorded_at", NEW_ENTRY_TIME)
                        .copy("ledger.entry_lines", FIRST_LINE, "entry_id", NEW_ENTRY)
                        .copy("ledger.entry_lines", SECOND_LINE, "entry_id", NEW_ENTRY)
                        .copy("ledger.balance_deltas", DELTA, "entry_id", NEW_ENTRY, "amount", "1")
                        .copy(
                                "ledger.balance_deltas",
                                SECOND_DELTA,
                                "entry_id",
                                NEW_ENTRY,
                                "amount",
                                "999999999999999"),
                Case.violates("ledger.balance_deltas.balance_deltas_side_known", "a delta on no side")
                        .copy("ledger.balance_deltas", DELTA, "side", "'bogus'"),
                Case.violates("ledger.balance_deltas.balance_deltas_line_fk", "a delta of a line that does not exist")
                        .copy("ledger.balance_deltas", DELTA, "line_no", "3"),
                Case.violates("ledger.balance_deltas.balance_deltas_insert_only", "a delta's amount changed")
                        .update("ledger.balance_deltas", DELTA, "amount = amount + 1")
                        .state("23001")
                        .saying("UPDATE on ledger.balance_deltas refused"),
                Case.accepts("ledger.balance_deltas.balance_deltas_insert_only", "a delta folded and deleted")
                        .delete("ledger.balance_deltas", DELTA),
                Case.violates("ledger.balance_deltas.balance_deltas_no_truncate", "the deltas truncated")
                        .truncate("ledger.balance_deltas")
                        .saying("ledger.balance_deltas is never truncated")
                        .state("23001"),
                Case.violates("ledger.balance_deltas.balance_deltas_turnover_limit", "a delta past 2^53 - 1")
                        .update(
                                "ledger.balances",
                                DELTA_BALANCE,
                                "debits = 9007199254740991, " + "credits = 9007199254740991, updated_at = now()")
                        .copy("ledger.entries", MANUAL, "id", NEW_ENTRY, "recorded_at", NEW_ENTRY_TIME)
                        .copy("ledger.entry_lines", FIRST_LINE, "entry_id", NEW_ENTRY)
                        .copy("ledger.balance_deltas", DELTA, "entry_id", NEW_ENTRY)
                        .saying("would pass 2^53 - 1"),
                Case.violates("ledger.balance_deltas.balance_deltas_turnover_limit", "a delta on a stopped account")
                        .update("ledger.balances", DELTA_BALANCE, "folding_stopped_at = updated_at")
                        .copy("ledger.entries", MANUAL, "id", NEW_ENTRY, "recorded_at", NEW_ENTRY_TIME)
                        .copy("ledger.entry_lines", FIRST_LINE, "entry_id", NEW_ENTRY)
                        .copy("ledger.balance_deltas", DELTA, "entry_id", NEW_ENTRY)
                        .saying("would pass 2^53 - 1"),
                Case.accepts("ledger.balance_deltas.balance_deltas_turnover_limit", "a delta that ends at 2^53 - 1")
                        .update(
                                "ledger.balances",
                                DELTA_BALANCE,
                                "debits = " + ROOM.formatted("debit") + ", credits = " + ROOM.formatted("credit")
                                        + ", updated_at = now()")
                        .copy("ledger.entries", MANUAL, "id", NEW_ENTRY, "recorded_at", NEW_ENTRY_TIME)
                        .copy("ledger.entry_lines", FIRST_LINE, "entry_id", NEW_ENTRY)
                        .copy("ledger.balance_deltas", DELTA, "entry_id", NEW_ENTRY),
                Case.violates("ledger.balances.balances_available_non_negative", "a wallet holding more than it has")
                        .update("ledger.balances", WALLET_BALANCE, "held = credits - debits + 1"),
                Case.violates("ledger.balances.balances_available_non_negative", "a wallet below zero")
                        .update("ledger.balances", WALLET_BALANCE, "debits = credits + 1"),
                Case.accepts("ledger.balances.balances_available_non_negative", "a wallet holding all it has")
                        .update("ledger.balances", WALLET_BALANCE, "held = credits - debits, updated_at = now()"),
                Case.violates("ledger.balances.balances_constraint_known", "an unknown balance constraint")
                        .update("ledger.balances", SYSTEM_BALANCE, "balance_constraint = 'bogus'"),
                Case.violates("ledger.balances.balances_held_range", "a negative amount held")
                        .update("ledger.balances", WALLET_BALANCE, "held = -1"),
                Case.violates("ledger.balances.balances_held_range", "more held than a JSON number carries")
                        .update("ledger.balances", SYSTEM_BALANCE, "held = 9007199254740992"),
                Case.violates("ledger.balances.balances_held_where_constrained", "held on an unconstrained account")
                        .update("ledger.balances", SYSTEM_BALANCE, "held = 1"),
                Case.violates("ledger.balances.balances_normal_side_known", "a balance on no side")
                        .update("ledger.balances", SYSTEM_BALANCE, "normal_side = 'bogus'"),
                Case.violates("ledger.balances.balances_turnover_limit", "negative debits")
                        .update("ledger.balances", SYSTEM_BALANCE, "debits = -1"),
                Case.violates("ledger.balances.balances_turnover_limit", "credits beyond 2^53 - 1")
                        .update("ledger.balances", SYSTEM_BALANCE, "credits = 9007199254740992"),
                Case.accepts("ledger.balances.balances_turnover_limit", "debits and credits of 2^53 - 1")
                        .update(
                                "ledger.balances",
                                SYSTEM_BALANCE,
                                "debits = 9007199254740991, credits = 9007199254740991, updated_at = now()"),
                Case.violates("ledger.balances.balances_line_key", "the key a line names, twice")
                        .without("ledger.balances", "balances_pkey")
                        .copy("ledger.balances", SYSTEM_BALANCE),
                Case.violates("ledger.balances.balances_hold_key", "the key a hold names, twice")
                        .without("ledger.balances", "balances_pkey", "balances_line_key")
                        .copy("ledger.balances", SYSTEM_BALANCE),
                Case.violates("ledger.balances.balances_account_fk", "a balance of an account that does not exist")
                        .copy("ledger.balances", SYSTEM_BALANCE, "account_id", "uuidv7()"),
                Case.violates("ledger.balances.balances_account_fk", "a balance in another currency than its account")
                        .update("ledger.balances", "organization_id = ${org} AND currency = 'USD'", "currency = 'COP'"),
                Case.violates("ledger.balances.balances_keep", "a balance's normal side changed")
                        .update(
                                "ledger.balances",
                                SYSTEM_BALANCE + " AND normal_side = 'credit'",
                                "normal_side = 'debit'")
                        .state("23001")
                        .saying("only debits, credits, held, updated_at and folding_stopped_at may change"),
                Case.violates("ledger.balances.balances_keep", "the folding of an account resumed")
                        .update("ledger.balances", SYSTEM_BALANCE, "folding_stopped_at = updated_at")
                        .update(
                                "ledger.balances",
                                SYSTEM_BALANCE + " AND folding_stopped_at IS NOT NULL",
                                "folding_stopped_at = NULL")
                        .state("23001")
                        .saying("stopped once and never resumed"),
                Case.violates("ledger.balances.balances_folding_stopped", "the folding of a wallet stopped")
                        .update("ledger.balances", WALLET_BALANCE, "folding_stopped_at = updated_at"),
                Case.accepts("ledger.balances.balances_folding_stopped", "the folding of a system account stopped")
                        .update("ledger.balances", SYSTEM_BALANCE, "folding_stopped_at = updated_at"),
                Case.violates("ledger.balances.balances_keep", "a balance nothing names deleted")
                        .copy("accounts.accounts", "id = ${customAccount}", "id", NEW_ACCOUNT, "code", "'5000.DELETED'")
                        .copy("ledger.balances", "account_id = ${customAccount}", "account_id", NEW_ACCOUNT)
                        .delete("ledger.balances", "account_id = " + NEW_ACCOUNT)
                        .state("23001")
                        .saying("rows of ledger.balances are never deleted"),
                Case.violates("ledger.balances.balances_no_truncate", "the balances truncated")
                        .truncate("ledger.balances")
                        .saying("ledger.balances is never truncated")
                        .state("23001"),
                Case.violates("ledger.entries.entries_description_length", "an empty description")
                        .copy("ledger.entries", MANUAL, "description", "''"),
                Case.violates("ledger.entries.entries_description_length", "a description of 201 characters")
                        .copy("ledger.entries", MANUAL, "description", "repeat('d', 201)"),
                Case.violates("ledger.entries.entries_description_length", "a description with spaces around it")
                        .copy("ledger.entries", MANUAL, "description", "' ' || description"),
                Case.accepts("ledger.entries.entries_description_length", "a description of 200 characters")
                        .copy("ledger.entries", MANUAL, "id", "pg_temp.id_like(id)", "description", "repeat('d', 200)"),
                Case.violates("ledger.entries.entries_hold_capture_origin", "a capture that comes from no hold")
                        .copy("ledger.entries", MANUAL, "kind", "'hold_capture'"),
                Case.violates("ledger.entries.entries_hold_capture_origin", "an entry from a hold that is no capture")
                        .copy("ledger.entries", HOLD_CAPTURE, "kind", "'manual'"),
                Case.violates("ledger.entries.entries_incoming_payment_origin", "a payment's entry from no payment")
                        .copy("ledger.entries", MANUAL, "kind", "'incoming_payment'"),
                Case.violates("ledger.entries.entries_incoming_payment_origin", "a payment's entry made manual")
                        .copy("ledger.entries", INCOMING_PAYMENT, "kind", "'manual'"),
                Case.violates("ledger.entries.entries_kind_known", "an entry of an unknown kind")
                        .copy("ledger.entries", MANUAL, "kind", "'bogus'"),
                Case.violates("ledger.entries.entries_line_count_range", "an entry of one line")
                        .copy("ledger.entries", MANUAL, "line_count", "1"),
                Case.violates("ledger.entries.entries_line_count_range", "an entry of 101 lines")
                        .copy("ledger.entries", MANUAL, "line_count", "101"),
                Case.accepts("ledger.entries.entries_line_count_range", "an entry of 100 lines, as a new entry")
                        .copy("ledger.entries", MANUAL, "id", "pg_temp.id_like(id)", "line_count", "100"),
                Case.violates("ledger.entries.entries_manual_without_origin", "a manual entry with an origin")
                        .copy("ledger.entries", MANUAL, "origin_type", "'other'", "origin_id", "uuidv7()"),
                Case.violates("ledger.entries.entries_manual_without_origin", "a reversal with an origin")
                        .copy("ledger.entries", REVERSAL, "origin_type", "'other'", "origin_id", "uuidv7()"),
                Case.accepts("ledger.entries.entries_manual_without_origin", "a manual entry with no origin")
                        .copy("ledger.entries", MANUAL, "id", "pg_temp.id_like(id)"),
                Case.violates("ledger.entries.entries_origin_complete", "an origin type with no identifier")
                        .copy("ledger.entries", PAYOUT_REQUEST, "origin_id", "NULL"),
                Case.violates("ledger.entries.entries_origin_complete", "an origin identifier with no type")
                        .copy("ledger.entries", PAYOUT_REQUEST, "origin_type", "NULL"),
                Case.violates("ledger.entries.entries_origin_type_format", "an origin type with spaces and capitals")
                        .copy("ledger.entries", PAYOUT_REQUEST, "origin_type", "'Payout Step'"),
                Case.violates("ledger.entries.entries_payment_return_origin", "a return's entry from no return")
                        .copy("ledger.entries", MANUAL, "kind", "'payment_return'"),
                Case.violates("ledger.entries.entries_payment_return_origin", "a return's entry made a payout step")
                        .copy("ledger.entries", PAYMENT_RETURN, "kind", "'payout_request'"),
                Case.violates("ledger.entries.entries_payout_origin", "a payout's step from no payout")
                        .copy("ledger.entries", MANUAL, "kind", "'payout_settlement'"),
                Case.violates("ledger.entries.entries_payout_origin", "a payout's step made an adjustment")
                        .copy("ledger.entries", PAYOUT_REQUEST, "kind", "'reconciliation_adjustment'"),
                Case.violates("ledger.entries.entries_reconciliation_adjustment_origin", "an adjustment with no origin")
                        .copy("ledger.entries", MANUAL, "kind", "'reconciliation_adjustment'"),
                Case.violates("ledger.entries.entries_recorded_at_is_id_time", "an instant not its identifier's")
                        .copy("ledger.entries", MANUAL, "recorded_at", "recorded_at + interval '1 millisecond'"),
                Case.violates("ledger.entries.entries_recorded_at_is_id_time", "an identifier of version 4")
                        .copy("ledger.entries", MANUAL, "id", VERSION_4),
                Case.violates("ledger.entries.entries_reversal_link", "a reversal that reverses nothing")
                        .copy("ledger.entries", REVERSAL, "reverses_entry_id", "NULL"),
                Case.violates("ledger.entries.entries_reversal_link", "a manual entry that reverses another")
                        .copy("ledger.entries", MANUAL, "reverses_entry_id", "${customEntry}"),
                Case.violates("ledger.entries.entries_line_key", "the key a line names, twice")
                        .without("ledger.entries", "entries_pkey")
                        .copy("ledger.entries", MANUAL),
                Case.violates("ledger.entries.entries_origin_key", "the key a payment names, twice")
                        .without("ledger.entries", "entries_pkey")
                        .copy("ledger.entries", INCOMING_PAYMENT, "line_count", "line_count + 1"),
                Case.violates("ledger.entries.entries_kind_origin_key", "the key a payout step names, twice")
                        .without("ledger.entries", "entries_pkey", "entries_origin_key")
                        .copy("ledger.entries", PAYOUT_REQUEST, "line_count", "line_count + 1"),
                Case.violates("ledger.entries.entries_reversed_once", "an entry reversed twice")
                        .copy("ledger.entries", REVERSAL, "id", "pg_temp.id_like(id)"),
                Case.violates("ledger.entries.entries_one_per_payment", "a second entry of one payment")
                        .copy("ledger.entries", INCOMING_PAYMENT, "id", "pg_temp.id_like(id)"),
                Case.violates("ledger.entries.entries_one_per_payment", "a second entry of one return")
                        .copy("ledger.entries", PAYMENT_RETURN, "id", "pg_temp.id_like(id)"),
                Case.violates("ledger.entries.entries_one_per_payout_step", "a payout requested twice")
                        .copy("ledger.entries", PAYOUT_REQUEST, "id", "pg_temp.id_like(id)"),
                Case.accepts("ledger.entries.entries_one_per_payout_step", "another step of one payout")
                        .copy(
                                "ledger.entries",
                                PAYOUT_REQUEST + " AND origin_id = ${cancelledPayout}",
                                "id",
                                "pg_temp.id_like(id)",
                                "kind",
                                "'payout_settlement'"),
                Case.violates("ledger.entries.entries_one_per_resolution", "a resolution adjusted twice")
                        .copy("ledger.entries", ADJUSTMENT, "id", "pg_temp.id_like(id)"),
                Case.violates("ledger.entries.entries_append_only", "an entry's description changed")
                        .update("ledger.entries", MANUAL, "description = 'Changed'")
                        .state("23001")
                        .saying("UPDATE on ledger.entries refused"),
                Case.violates("ledger.entries.entries_append_only", "an entry deleted")
                        .delete("ledger.entries", MANUAL)
                        .state("23001")
                        .saying("DELETE on ledger.entries refused"),
                Case.violates("ledger.entries.entries_checked", "an entry with none of its lines")
                        .copy("ledger.entries", MANUAL, "id", "pg_temp.id_like(id)")
                        .deferred()
                        .state("23514")
                        .saying("lines but declares"),
                Case.violates("ledger.entries.entries_checked", "an entry that does not balance")
                        .copy("ledger.entries", MANUAL, "id", NEW_ENTRY, "recorded_at", NEW_ENTRY_TIME)
                        .copy("ledger.entry_lines", FIRST_LINE, "entry_id", NEW_ENTRY, "amount", "amount + 1")
                        .copy("ledger.entry_lines", SECOND_LINE, "entry_id", NEW_ENTRY)
                        .deferred()
                        .state("23514")
                        .saying("does not balance"),
                Case.violates("ledger.entries.entries_checked", "an entry that moves more than an entry may")
                        .copy(
                                "ledger.entries",
                                MANUAL,
                                "id",
                                NEW_ENTRY,
                                "recorded_at",
                                NEW_ENTRY_TIME,
                                "line_count",
                                "4")
                        .copy(
                                "ledger.entry_lines",
                                FIRST_LINE,
                                "entry_id",
                                NEW_ENTRY,
                                "line_count",
                                "4",
                                "amount",
                                "999999999999999")
                        .copy(
                                "ledger.entry_lines",
                                FIRST_LINE,
                                "entry_id",
                                NEW_ENTRY,
                                "line_count",
                                "4",
                                "line_no",
                                "2",
                                "amount",
                                "999999999999999")
                        .copy(
                                "ledger.entry_lines",
                                SECOND_LINE,
                                "entry_id",
                                NEW_ENTRY,
                                "line_count",
                                "4",
                                "line_no",
                                "3",
                                "amount",
                                "999999999999999")
                        .copy(
                                "ledger.entry_lines",
                                SECOND_LINE,
                                "entry_id",
                                NEW_ENTRY,
                                "line_count",
                                "4",
                                "line_no",
                                "4",
                                "amount",
                                "999999999999999")
                        .deferred()
                        .state("23514")
                        .saying("does not balance"),
                Case.accepts("ledger.entries.entries_checked", "an entry that moves the limit of an entry")
                        .copy("ledger.entries", MANUAL, "id", NEW_ENTRY, "recorded_at", NEW_ENTRY_TIME)
                        .copy("ledger.entry_lines", FIRST_LINE, "entry_id", NEW_ENTRY, "amount", "999999999999999")
                        .copy("ledger.entry_lines", SECOND_LINE, "entry_id", NEW_ENTRY, "amount", "999999999999999")
                        .deferred(),
                Case.violates("ledger.entries.entries_checked", "a reversal of a reversal")
                        .copy(
                                "ledger.entries",
                                REVERSAL,
                                "id",
                                NEW_ENTRY,
                                "recorded_at",
                                NEW_ENTRY_TIME,
                                "reverses_entry_id",
                                "${reversalEntry}")
                        .copy("ledger.entry_lines", REVERSAL_FIRST_LINE, "entry_id", NEW_ENTRY)
                        .copy("ledger.entry_lines", REVERSAL_SECOND_LINE, "entry_id", NEW_ENTRY)
                        .deferred()
                        .state("23514")
                        .saying("cannot reverse"),
                Case.violates("ledger.entries.entries_checked", "a reversal that does not mirror its original")
                        .copy(
                                "ledger.entries",
                                REVERSAL,
                                "id",
                                NEW_ENTRY,
                                "recorded_at",
                                NEW_ENTRY_TIME,
                                "reverses_entry_id",
                                "${customEntry}")
                        .copy("ledger.entry_lines", REVERSAL_FIRST_LINE, "entry_id", NEW_ENTRY)
                        .copy("ledger.entry_lines", REVERSAL_SECOND_LINE, "entry_id", NEW_ENTRY)
                        .deferred()
                        .state("23514")
                        .saying("does not mirror"),
                Case.violates("ledger.entries.entries_checked", "a capture that no hold names")
                        .copy(
                                "ledger.entries",
                                MANUAL,
                                "id",
                                NEW_ENTRY,
                                "recorded_at",
                                NEW_ENTRY_TIME,
                                "kind",
                                "'hold_capture'",
                                "origin_type",
                                "'hold'",
                                "origin_id",
                                "${activeHold}")
                        .copy("ledger.entry_lines", FIRST_LINE, "entry_id", NEW_ENTRY)
                        .copy("ledger.entry_lines", SECOND_LINE, "entry_id", NEW_ENTRY)
                        .deferred()
                        .state("23514")
                        .saying("records the capture of no hold"),
                Case.violates("ledger.entries.entries_no_truncate", "the entries truncated")
                        .truncate("ledger.entries")
                        .saying("ledger.entries is never truncated")
                        .state("23001"),
                Case.violates("ledger.entry_lines.entry_lines_amount_range", "a line of nothing")
                        .copy("ledger.entry_lines", FIRST_LINE, "amount", "0"),
                Case.violates("ledger.entry_lines.entry_lines_amount_range", "a line above an entry's limit")
                        .copy("ledger.entry_lines", FIRST_LINE, "amount", "1000000000000000"),
                Case.accepts("ledger.entry_lines.entry_lines_amount_range", "lines of 1 and 999999999999999")
                        .copy("ledger.entries", MANUAL, "id", NEW_ENTRY, "recorded_at", NEW_ENTRY_TIME)
                        .copy("ledger.entry_lines", FIRST_LINE, "entry_id", NEW_ENTRY, "amount", "1")
                        .copy("ledger.entry_lines", SECOND_LINE, "entry_id", NEW_ENTRY, "amount", "999999999999999"),
                Case.violates("ledger.entry_lines.entry_lines_number_in_range", "a line numbered zero")
                        .copy("ledger.entry_lines", FIRST_LINE, "line_no", "0"),
                Case.violates("ledger.entry_lines.entry_lines_number_in_range", "a line beyond its line count")
                        .copy("ledger.entry_lines", FIRST_LINE, "line_no", "3"),
                Case.violates("ledger.entry_lines.entry_lines_side_known", "a line on no side")
                        .copy("ledger.entry_lines", FIRST_LINE, "side", "'bogus'"),
                Case.violates("ledger.entry_lines.entry_lines_entry_fk", "a line added to a committed entry")
                        .copy("ledger.entry_lines", FIRST_LINE, "line_no", "3", "line_count", "3"),
                Case.violates("ledger.entry_lines.entry_lines_account_fk", "a line in another currency")
                        .copy("ledger.entries", MANUAL, "id", NEW_ENTRY, "recorded_at", NEW_ENTRY_TIME)
                        .copy("ledger.entry_lines", FIRST_LINE, "entry_id", NEW_ENTRY, "currency", "'USD'"),
                Case.violates("ledger.entry_lines.entry_lines_account_fk", "a line on a group account")
                        .copy("ledger.entries", MANUAL, "id", NEW_ENTRY, "recorded_at", NEW_ENTRY_TIME)
                        .copy(
                                "ledger.entry_lines",
                                FIRST_LINE,
                                "entry_id",
                                NEW_ENTRY,
                                "account_id",
                                "(SELECT id FROM accounts.accounts WHERE organization_id = ${org} AND code = '1000')"),
                Case.violates("ledger.entry_lines.entry_lines_append_only", "a line's amount changed")
                        .update("ledger.entry_lines", FIRST_LINE, "amount = amount + 1")
                        .state("23001")
                        .saying("UPDATE on ledger.entry_lines refused"),
                Case.violates("ledger.entry_lines.entry_lines_append_only", "a line deleted")
                        .delete("ledger.entry_lines", FIRST_LINE)
                        .state("23001")
                        .saying("DELETE on ledger.entry_lines refused"),
                Case.violates("ledger.entry_lines.entry_lines_no_truncate", "the lines truncated")
                        .truncate("ledger.entry_lines")
                        .saying("ledger.entry_lines is never truncated")
                        .state("23001"),
                Case.violates("ledger.holds.holds_amount_range", "a hold of nothing")
                        .update("ledger.holds", ACTIVE, "amount = 0"),
                Case.violates("ledger.holds.holds_amount_range", "a hold above an entry's limit")
                        .update("ledger.holds", ACTIVE, "amount = 1000000000000000"),
                Case.accepts("ledger.holds.holds_amount_range", "holds of 1 and of 999999999999999")
                        .copy("ledger.holds", ACTIVE, "id", "pg_temp.id_like(id)", "amount", "1")
                        .copy("ledger.holds", ACTIVE, "id", "pg_temp.id_like(id)", "amount", "999999999999999"),
                Case.violates("ledger.holds.holds_capture_complete", "a capture with no amount")
                        .update("ledger.holds", ACTIVE, "status = 'captured'"),
                Case.violates("ledger.holds.holds_capture_complete", "a capture with no entry")
                        .update("ledger.holds", CAPTURED, "capture_entry_id = NULL"),
                Case.violates("ledger.holds.holds_captured_amount_range", "a capture of more than the hold")
                        .update("ledger.holds", CAPTURED, "captured_amount = amount + 1"),
                Case.violates("ledger.holds.holds_captured_amount_range", "a capture of nothing")
                        .update("ledger.holds", CAPTURED, "captured_amount = 0"),
                Case.accepts("ledger.holds.holds_captured_amount_range", "a hold captured whole")
                        .copy(
                                "ledger.holds",
                                ACTIVE,
                                "id",
                                NEW_HOLD,
                                "created_at",
                                NEW_HOLD_TIME,
                                "expires_at",
                                NEW_HOLD_TIME + " + interval '1 hour'",
                                "amount",
                                CAPTURED_AMOUNT)
                        .copy(
                                "ledger.entries",
                                "id = " + CAPTURE_OF_HOLD,
                                "id",
                                NEW_CAPTURE,
                                "recorded_at",
                                NEW_CAPTURE_TIME,
                                "origin_id",
                                NEW_HOLD)
                        .sql(NEW_CAPTURE_LINES)
                        .update(
                                "ledger.holds",
                                "id = " + NEW_HOLD,
                                "status = 'captured', resolved_at = "
                                        + NEW_CAPTURE_TIME + ", resolved_by = created_by, captured_amount = amount, "
                                        + "capture_entry_id = " + NEW_CAPTURE),
                Case.violates("ledger.holds.holds_created_at_is_id_time", "an instant not its identifier's")
                        .update("ledger.holds", ACTIVE, "created_at = created_at + interval '1 millisecond'"),
                Case.violates("ledger.holds.holds_created_at_is_id_time", "an identifier of version 4")
                        .copy("ledger.holds", ACTIVE, "id", VERSION_4),
                Case.violates("ledger.holds.holds_description_length", "an empty description")
                        .update("ledger.holds", ACTIVE, "description = ''"),
                Case.violates("ledger.holds.holds_description_length", "a description of 201 characters")
                        .update("ledger.holds", ACTIVE, "description = repeat('d', 201)"),
                Case.violates("ledger.holds.holds_description_length", "a description with spaces around it")
                        .update("ledger.holds", ACTIVE, "description = description || ' '"),
                Case.accepts("ledger.holds.holds_description_length", "a description of 200 characters")
                        .copy("ledger.holds", ACTIVE, "id", "pg_temp.id_like(id)", "description", "repeat('d', 200)"),
                Case.violates("ledger.holds.holds_expiry_range", "a hold of 59 seconds")
                        .update("ledger.holds", ACTIVE, "expires_at = created_at + interval '59 seconds'"),
                Case.violates("ledger.holds.holds_expiry_range", "a hold of 720 hours and a second")
                        .update("ledger.holds", ACTIVE, "expires_at = created_at + interval '720 hours 1 second'"),
                Case.accepts("ledger.holds.holds_expiry_range", "holds of 1 minute and of 720 hours")
                        .copy(
                                "ledger.holds",
                                ACTIVE,
                                "id",
                                "pg_temp.id_like(id)",
                                "expires_at",
                                "created_at + interval '1 minute'")
                        .copy(
                                "ledger.holds",
                                ACTIVE,
                                "id",
                                "pg_temp.id_like(id)",
                                "expires_at",
                                "created_at + interval '720 hours'"),
                Case.violates("ledger.holds.holds_origin_complete", "an origin type with no identifier")
                        .update("ledger.holds", ACTIVE, "origin_type = 'payment_refund'"),
                Case.violates("ledger.holds.holds_origin_type_format", "an origin type with spaces and capitals")
                        .update("ledger.holds", ACTIVE, "origin_type = 'Payment Refund', origin_id = uuidv7()"),
                Case.violates("ledger.holds.holds_resolution_time", "an active hold with a resolution instant")
                        .update("ledger.holds", ACTIVE, "resolved_at = created_at + interval '1 second'"),
                Case.violates("ledger.holds.holds_resolution_time", "a release before the hold was placed")
                        .update("ledger.holds", RELEASED, "resolved_at = created_at - interval '1 second'"),
                Case.violates("ledger.holds.holds_resolved_in_time", "a capture at the expiry")
                        .update("ledger.holds", CAPTURED, "resolved_at = expires_at"),
                Case.violates("ledger.holds.holds_resolved_in_time", "an expiry before its instant")
                        .update("ledger.holds", EXPIRED, "resolved_at = expires_at - interval '1 second'"),
                Case.violates("ledger.holds.holds_resolver", "a release by no one")
                        .update("ledger.holds", RELEASED, "resolved_by = NULL"),
                Case.violates("ledger.holds.holds_resolver", "an expiry by someone")
                        .update("ledger.holds", EXPIRED, "resolved_by = created_by"),
                Case.violates("ledger.holds.holds_status_known", "a hold of an unknown status")
                        .update("ledger.holds", EXPIRED, "status = 'bogus'"),
                Case.violates("ledger.holds.holds_account_fk", "a hold on an account that may go negative")
                        .copy("ledger.holds", ACTIVE, "id", "pg_temp.id_like(id)", "account_id", PAYOUT_BANK),
                Case.violates("ledger.holds.holds_account_fk", "a hold in another currency than its account")
                        .copy("ledger.holds", ACTIVE, "id", "pg_temp.id_like(id)", "currency", "'USD'"),
                Case.violates("ledger.holds.holds_origin_key", "the key a payment names, twice")
                        .without("ledger.holds", "holds_pkey")
                        .copy("ledger.holds", "organization_id = ${org} AND origin_type = 'incoming_payment'"),
                Case.violates("ledger.holds.holds_capture_entry_unique", "one entry capturing two holds")
                        .copy("ledger.holds", CAPTURED, "id", "pg_temp.id_like(id)"),
                Case.violates("ledger.holds.holds_resolved_once", "a hold placed already released")
                        .copy("ledger.holds", RELEASED, "id", "pg_temp.id_like(id)")
                        .state("23514")
                        .saying("every hold is born active"),
                Case.violates("ledger.holds.holds_resolved_once", "a hold deleted")
                        .copy(
                                "ledger.holds",
                                ACTIVE,
                                "id",
                                NEW_HOLD,
                                "created_at",
                                NEW_HOLD_TIME,
                                "expires_at",
                                NEW_HOLD_TIME + " + interval '1 day'")
                        .delete("ledger.holds", "id = " + NEW_HOLD)
                        .state("23001")
                        .saying("rows of ledger.holds are never deleted"),
                Case.violates("ledger.holds.holds_resolved_once", "an expired hold released")
                        .update("ledger.holds", EXPIRED, "status = 'released', resolved_by = created_by")
                        .state("23001")
                        .saying("cannot become"),
                Case.violates("ledger.holds.holds_resolved_once", "a released hold made active again")
                        .update("ledger.holds", RELEASED, "status = 'active', resolved_at = NULL, resolved_by = NULL")
                        .state("23001")
                        .saying("cannot become"),
                Case.violates("ledger.holds.holds_resolved_once", "a release that also changes the amount")
                        .update(
                                "ledger.holds",
                                ACTIVE,
                                "status = 'released', resolved_at = created_at + interval "
                                        + "'1 second', resolved_by = created_by, amount = amount + 1")
                        .state("23001")
                        .saying("only the resolution of a hold may change"),
                Case.violates("ledger.holds.holds_resolved_once", "a capture recorded by a manual entry")
                        .update(
                                "ledger.holds",
                                ACTIVE,
                                "status = 'captured', resolved_at = created_at + interval "
                                        + "'1 second', resolved_by = created_by, captured_amount = amount, "
                                        + "capture_entry_id = ${manualEntry}")
                        .state("23514")
                        .saying("does not record the capture"),
                Case.violates("ledger.holds.holds_resolved_once", "a capture whose entry takes out another amount")
                        .copy(
                                "ledger.holds",
                                ACTIVE,
                                "id",
                                NEW_HOLD,
                                "created_at",
                                NEW_HOLD_TIME,
                                "expires_at",
                                NEW_HOLD_TIME + " + interval '1 hour'",
                                "amount",
                                CAPTURED_AMOUNT)
                        .copy(
                                "ledger.entries",
                                "id = " + CAPTURE_OF_HOLD,
                                "id",
                                NEW_CAPTURE,
                                "recorded_at",
                                NEW_CAPTURE_TIME,
                                "origin_id",
                                NEW_HOLD)
                        .sql(NEW_CAPTURE_LINES)
                        .update(
                                "ledger.holds",
                                "id = " + NEW_HOLD,
                                "status = 'captured', resolved_at = "
                                        + NEW_CAPTURE_TIME
                                        + ", resolved_by = created_by, captured_amount = amount - 1, "
                                        + "capture_entry_id = " + NEW_CAPTURE)
                        .state("23514")
                        .saying("does not record the capture"),
                Case.accepts("ledger.holds.holds_resolved_once", "an active hold released")
                        .update(
                                "ledger.holds",
                                ACTIVE,
                                "status = 'released', resolved_at = created_at + interval "
                                        + "'1 second', resolved_by = created_by"),
                Case.violates("ledger.holds.holds_no_truncate", "the holds truncated")
                        .truncate("ledger.holds")
                        .saying("ledger.holds is never truncated")
                        .state("23001"),
                Case.violates("ledger.movements.movements_amount_range", "a movement of nothing")
                        .update("ledger.movements", MOVEMENT, "amount = 0"),
                Case.violates("ledger.movements.movements_amount_range", "a movement above an entry's limit")
                        .update("ledger.movements", MOVEMENT, "amount = 1000000000000000"),
                Case.accepts("ledger.movements.movements_amount_range", "a movement of 999999999999999")
                        .update("ledger.movements", MOVEMENT, "amount = 999999999999999"),
                Case.violates("ledger.movements.movements_origin_complete", "an origin type with no identifier")
                        .update("ledger.movements", MOVEMENT, "origin_type = 'payout'"),
                Case.violates("ledger.movements.movements_side_known", "a movement on no side")
                        .update("ledger.movements", MOVEMENT, "side = 'bogus'"),
                Case.violates("ledger.movements_projection.movements_projection_generation", "a negative generation")
                        .update("ledger.movements_projection", PROJECTION, "generation = -1"),
                Case.violates("ledger.movements_projection.movements_projection_one", "a projection of another name")
                        .update("ledger.movements_projection", PROJECTION, "name = 'other'"),
                Case.violates("ledger.movements_projection.movements_projection_status_known", "an unknown status")
                        .update("ledger.movements_projection", PROJECTION, "status = 'bogus'"),
                Case.violates("ledger.seal_chains.seal_chains_head", "a head with no fingerprint")
                        .update("ledger.seal_chains", CHAIN, "last_chain_sha256 = NULL"),
                Case.violates("ledger.seal_chains.seal_chains_head", "a head with no instant")
                        .update("ledger.seal_chains", CHAIN, "last_sealed_at = NULL"),
                Case.violates("ledger.seal_chains.seal_chains_number", "a head below zero")
                        .update("ledger.seal_chains", CHAIN, "last_number = -1"),
                Case.violates("ledger.seal_chains.seal_chains_sha256", "a fingerprint of one byte")
                        .update("ledger.seal_chains", CHAIN, "last_chain_sha256 = '\\x01'::bytea"),
                Case.violates("ledger.seal_chains.seal_chains_keep", "a head that skips a seal")
                        .update("ledger.seal_chains", CHAIN, "last_number = last_number + 2")
                        .state("23001")
                        .saying("moves one seal at a time"),
                Case.violates("ledger.seal_chains.seal_chains_keep", "a head deleted")
                        .delete("ledger.seal_chains", CHAIN)
                        .state("23001")
                        .saying("is never deleted"),
                Case.accepts("ledger.seal_chains.seal_chains_keep", "a head that moves one seal")
                        .update(
                                "ledger.seal_chains",
                                CHAIN,
                                "last_number = last_number + 1, "
                                        + "last_chain_sha256 = sha256(last_chain_sha256), last_sealed_at = now()"),
                Case.violates("ledger.seal_chains.seal_chains_no_truncate", "the chains truncated")
                        .truncate("ledger.seal_chains")
                        .saying("ledger.seal_chains is never truncated")
                        .state("23001"),
                Case.violates("ledger.seals.seals_chain_sha256", "a fingerprint of one byte")
                        .copy("ledger.seals", SEAL, "chain_sha256", "'\\x01'::bytea"),
                Case.violates("ledger.seals.seals_counts", "a seal of no entries")
                        .copy("ledger.seals", SEAL, "entry_count", "0"),
                Case.violates("ledger.seals.seals_counts", "fewer lines than two per entry")
                        .copy("ledger.seals", SEAL, "line_count", "2 * entry_count - 1"),
                Case.accepts("ledger.seals.seals_counts", "a seal of one entry of two lines, complete")
                        .copy("ledger.entries", MANUAL, "id", NEW_ENTRY, "recorded_at", NEW_ENTRY_TIME)
                        .copy("ledger.entry_lines", FIRST_LINE, "entry_id", NEW_ENTRY)
                        .copy("ledger.entry_lines", SECOND_LINE, "entry_id", NEW_ENTRY)
                        .copy("ledger.seals", SEAL, SECOND_SEAL)
                        .copy("ledger.sealed_entries", SEALED, "entry_id", NEW_ENTRY, "seal_number", "2")
                        .copy(
                                "ledger.seal_totals",
                                TOTAL + " AND currency = 'COP'",
                                "seal_number",
                                "2",
                                "debits",
                                MANUAL_DEBITS,
                                "credits",
                                MANUAL_CREDITS)
                        .deferred(),
                Case.violates("ledger.seals.seals_entries_fingerprint", "a fingerprint not of its digests")
                        .copy("ledger.seals", SEAL, "entries_sha256", "sha256(entries_sha256)"),
                Case.violates("ledger.seals.seals_entry_digests", "a digest missing")
                        .copy(
                                "ledger.seals",
                                SEAL,
                                "entry_digests",
                                "substring(entry_digests from 33)",
                                "entries_sha256",
                                "sha256(substring(entry_digests from 33))"),
                Case.violates("ledger.seals.seals_entry_list", "a list one entry short")
                        .copy("ledger.seals", SEAL, "entry_ids", "trim_array(entry_ids, 1)"),
                Case.violates("ledger.seals.seals_entry_list", "a first entry that is not the list's first")
                        .copy("ledger.seals", SEAL, "first_entry_id", "last_entry_id"),
                Case.violates("ledger.seals.seals_follow_previous", "a second seal that names no previous one")
                        .copy("ledger.seals", SEAL, "number", "2"),
                Case.violates("ledger.seals.seals_follow_previous", "a previous seal named with no fingerprint")
                        .copy("ledger.seals", SEAL, "number", "2", "previous_number", "1"),
                Case.violates("ledger.seals.seals_follow_previous", "a seal that names the one two back")
                        .copy(
                                "ledger.seals",
                                SEAL,
                                "number",
                                "3",
                                "previous_number",
                                "1",
                                "previous_sha256",
                                "chain_sha256"),
                Case.violates("ledger.seals.seals_follow_previous", "a previous fingerprint of one byte")
                        .copy(
                                "ledger.seals",
                                SEAL,
                                "number",
                                "2",
                                "previous_number",
                                "1",
                                "previous_sha256",
                                "'\\x01'::bytea"),
                Case.violates("ledger.seals.seals_format_known", "a seal of an unknown format")
                        .copy("ledger.seals", SEAL, "format_version", "2"),
                Case.violates("ledger.seals.seals_number_range", "a seal numbered zero")
                        .without("ledger.seals", "seals_follow_previous")
                        .copy("ledger.seals", SEAL, "number", "0"),
                Case.violates("ledger.seals.seals_chain_key", "the key a following seal names, twice")
                        .without("ledger.seals", "seals_pkey")
                        .copy("ledger.seals", SEAL),
                Case.violates("ledger.seals.seals_previous_fk", "a seal naming a fingerprint its previous lacks")
                        .copy(
                                "ledger.seals",
                                SEAL,
                                "number",
                                "2",
                                "previous_number",
                                "1",
                                "previous_sha256",
                                "sha256(entries_sha256)"),
                Case.violates("ledger.seals.seals_insert_only", "a seal's instant changed")
                        .update("ledger.seals", SEAL, "sealed_at = sealed_at + interval '1 second'")
                        .state("23001")
                        .saying("UPDATE on ledger.seals refused"),
                Case.violates("ledger.seals.seals_insert_only", "a seal deleted")
                        .delete("ledger.seals", SEAL)
                        .state("23001")
                        .saying("DELETE on ledger.seals refused"),
                Case.violates("ledger.seals.seals_checked", "a seal that holds none of the entries it lists")
                        .copy(
                                "ledger.seals",
                                SEAL,
                                "number",
                                "2",
                                "previous_number",
                                "1",
                                "previous_sha256",
                                "chain_sha256",
                                "chain_sha256",
                                "sha256(chain_sha256)")
                        .deferred()
                        .state("23514")
                        .saying("but holds"),
                Case.violates("ledger.seals.seals_checked", "a seal with no totals of what it holds")
                        .copy("ledger.entries", MANUAL, "id", NEW_ENTRY, "recorded_at", NEW_ENTRY_TIME)
                        .copy("ledger.entry_lines", FIRST_LINE, "entry_id", NEW_ENTRY)
                        .copy("ledger.entry_lines", SECOND_LINE, "entry_id", NEW_ENTRY)
                        .copy("ledger.seals", SEAL, SECOND_SEAL)
                        .copy("ledger.sealed_entries", SEALED, "entry_id", NEW_ENTRY, "seal_number", "2")
                        .deferred()
                        .state("23514")
                        .saying("do not match its entries"),
                Case.violates("ledger.seals.seals_no_truncate", "the seals truncated")
                        .truncate("ledger.seals")
                        .saying("ledger.seals is never truncated")
                        .state("23001"),
                Case.violates("ledger.seal_totals.seal_totals_balanced", "debits that are not the credits")
                        .copy("ledger.seal_totals", TOTAL, "credits", "debits + 1"),
                Case.violates("ledger.seal_totals.seal_totals_balanced", "totals of nothing")
                        .copy("ledger.seal_totals", TOTAL, "debits", "0", "credits", "0"),
                Case.violates("ledger.seal_totals.seal_totals_currency", "a currency in lower case")
                        .copy("ledger.seal_totals", TOTAL, "currency", "'cop'"),
                Case.violates("ledger.seal_totals.seal_totals_seal_fk", "totals of a seal that does not exist")
                        .copy("ledger.seal_totals", TOTAL, "seal_number", "2"),
                Case.violates("ledger.seal_totals.seal_totals_insert_only", "a seal's totals changed")
                        .update("ledger.seal_totals", TOTAL, "debits = debits + 1, credits = credits + 1")
                        .state("23001")
                        .saying("UPDATE on ledger.seal_totals refused"),
                Case.violates("ledger.seal_totals.seal_totals_insert_only", "a seal's totals deleted")
                        .delete("ledger.seal_totals", TOTAL)
                        .state("23001")
                        .saying("DELETE on ledger.seal_totals refused"),
                Case.violates("ledger.seal_totals.seal_totals_no_truncate", "the totals truncated")
                        .truncate("ledger.seal_totals")
                        .saying("ledger.seal_totals is never truncated")
                        .state("23001"),
                Case.violates("ledger.sealed_entries.sealed_entries_entry_fk", "an entry that does not exist, sealed")
                        .copy("ledger.sealed_entries", SEALED, "entry_id", "uuidv7()"),
                Case.violates("ledger.sealed_entries.sealed_entries_seal_fk", "an entry in a seal that does not exist")
                        .copy("ledger.entries", MANUAL, "id", NEW_ENTRY, "recorded_at", NEW_ENTRY_TIME)
                        .copy("ledger.sealed_entries", SEALED, "entry_id", NEW_ENTRY, "seal_number", "2"),
                Case.violates("ledger.sealed_entries.sealed_entries_insert_only", "an entry moved to another seal")
                        .update("ledger.sealed_entries", SEALED, "seal_number = seal_number + 1")
                        .state("23001")
                        .saying("UPDATE on ledger.sealed_entries refused"),
                Case.violates("ledger.sealed_entries.sealed_entries_insert_only", "an entry taken out of its seal")
                        .delete("ledger.sealed_entries", SEALED)
                        .state("23001")
                        .saying("DELETE on ledger.sealed_entries refused"),
                Case.violates("ledger.sealed_entries.sealed_entries_no_truncate", "the sealed entries truncated")
                        .truncate("ledger.sealed_entries")
                        .saying("ledger.sealed_entries is never truncated")
                        .state("23001"));
    }
}
