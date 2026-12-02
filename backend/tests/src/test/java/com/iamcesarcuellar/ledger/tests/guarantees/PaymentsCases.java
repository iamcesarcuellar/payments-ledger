package com.iamcesarcuellar.ledger.tests.guarantees;

import java.util.ArrayList;
import java.util.List;

/** The guarantees of the payments schema: enrollments, payment keys, incoming payments, their returns and refunds. */
final class PaymentsCases {

    private static final String PARTICIPANT = "organization_id = ${org}";
    private static final String ACTIVE_KEY = "organization_id = ${org} AND status = 'active'";
    private static final String CANCELLED_KEY = "id = ${cancelledKey}";
    private static final String PENDING_KEY = "organization_id = ${org} AND status = 'pending'";
    private static final String REFUSED_KEY = "organization_id = ${org} AND status = 'refused'";
    private static final String COMPLETED = "id = ${customerPayment}";
    private static final String RELEASED = "id = ${merchantPayment}";
    private static final String RETURNED = "id = ${returnedPayment}";
    private static final String FAILED = "id = ${failedPayment}";
    private static final String REJECTED = "id = ${rejectedPayment}";
    private static final String HELD_RETURN = "payment_id = ${returnedPayment}";
    private static final String UNAPPLIED_RETURN = "payment_id = ${unappliedPayment}";
    private static final String REFUND = "id = ${refund}";
    private static final String BORN_TRANSACTION = "'TXCASEBORN0001'";
    private static final String BORN = "rail_transaction_id = " + BORN_TRANSACTION;
    // Rows a case writes whose identifiers name each other: a refund and the hold it comes from, and a return.
    private static final String NEW_HOLD = "'019b0000-0000-7000-8000-00000000c701'";
    private static final String NEW_REFUND = "'019b0000-0000-7000-8000-00000000c702'";
    private static final String NEW_RETURN = "'019b0000-0000-7000-8000-00000000c703'";
    // An identifier of version 4 carries no instant, so no instant is its own.
    private static final String VERSION_4 = "'6f1c2a3b-4d5e-4f60-8a7b-9c0d1e2f3a4b'";

    private PaymentsCases() {}

    static List<Case> cases() {
        return List.of(
                Case.violates("payments.rail_participants.rail_participants_id_format", "a participant of five digits")
                        .update("payments.rail_participants", PARTICIPANT, "participant_id = '12345'"),
                Case.violates("payments.rail_participants.rail_participants_id_unique", "one participant code twice")
                        .copy("payments.rail_participants", PARTICIPANT, "organization_id", "uuidv7()"),
                Case.violates("payments.rail_participants.rail_participants_keep", "an enrollment's instant changed")
                        .update("payments.rail_participants", PARTICIPANT, "enrolled_at = now()")
                        .state("23001"),
                Case.violates("payments.rail_participants.rail_participants_no_truncate", "the enrollments truncated")
                        .truncate("payments.rail_participants")
                        .saying("payments.rail_participants is never truncated")
                        .state("23001"),
                Case.violates("payments.rail_keys.rail_keys_sealed", "a rail key kept as it is")
                        .update(
                                "payments.rail_keys",
                                PARTICIPANT,
                                "signing_key = 'c3ludGhldGljLWtleS1vZi10aGUtdGVzdHMtMzJieXQ'"),
                Case.violates("payments.rail_keys.rail_keys_sealed", "a sealing under a key named with capitals")
                        .update("payments.rail_keys", PARTICIPANT, "signing_key = 'v1.Tests-1.' || repeat('A', 60)"),
                Case.accepts("payments.rail_keys.rail_keys_sealed", "a key sealed again under another key")
                        .update("payments.rail_keys", PARTICIPANT, "signing_key = 'v1.tests-2.' || repeat('A', 60)"),
                Case.violates("payments.rail_keys.rail_keys_keep", "a rail key's instant changed")
                        .update("payments.rail_keys", PARTICIPANT, "created_at = now()")
                        .state("23001"),
                Case.violates("payments.rail_keys.rail_keys_keep", "a rail key deleted")
                        .delete("payments.rail_keys", PARTICIPANT)
                        .state("23001"),
                Case.violates("payments.rail_keys.rail_keys_no_truncate", "the rail keys truncated")
                        .truncate("payments.rail_keys")
                        .saying("payments.rail_keys is never truncated")
                        .state("23001"),
                Case.violates("payments.wallet_keys.wallet_keys_activated", "an active key never activated")
                        .update("payments.wallet_keys", ACTIVE_KEY, "activated_at = NULL"),
                Case.violates("payments.wallet_keys.wallet_keys_cancelled", "an active key with a cancellation")
                        .update("payments.wallet_keys", ACTIVE_KEY, "cancelled_at = now()"),
                Case.violates("payments.wallet_keys.wallet_keys_cancelled", "a cancelled key with no instant of it")
                        .update("payments.wallet_keys", CANCELLED_KEY, "cancelled_at = NULL"),
                Case.violates("payments.wallet_keys.wallet_keys_cancelling", "a cancelling key no one asked to cancel")
                        .update("payments.wallet_keys", ACTIVE_KEY, "status = 'cancelling'"),
                Case.violates("payments.wallet_keys.wallet_keys_cancelling", "a cancelled key cancelled by no one")
                        .update("payments.wallet_keys", CANCELLED_KEY, "cancelled_by = NULL"),
                Case.violates("payments.wallet_keys.wallet_keys_cancelling", "an active key with a request to cancel")
                        .update("payments.wallet_keys", ACTIVE_KEY, "cancel_requested_at = now()"),
                Case.violates("payments.wallet_keys.wallet_keys_cancelling", "an active key cancelled by someone")
                        .update("payments.wallet_keys", ACTIVE_KEY, "cancelled_by = created_by"),
                Case.violates("payments.wallet_keys.wallet_keys_created_at_is_id_time", "created after its identifier")
                        .update("payments.wallet_keys", ACTIVE_KEY, "created_at = created_at + interval '1 second'"),
                Case.violates("payments.wallet_keys.wallet_keys_created_at_is_id_time", "an identifier of version 4")
                        .copy("payments.wallet_keys", ACTIVE_KEY, "id", VERSION_4),
                Case.violates("payments.wallet_keys.wallet_keys_refusal_known", "a refusal that does not exist")
                        .update("payments.wallet_keys", ACTIVE_KEY, "refusal = 'bogus'"),
                Case.violates("payments.wallet_keys.wallet_keys_refused", "an active key refused")
                        .update("payments.wallet_keys", ACTIVE_KEY, "refused_at = now(), refusal = 'taken'"),
                Case.violates("payments.wallet_keys.wallet_keys_refused", "a refused key with no refusal")
                        .update("payments.wallet_keys", ACTIVE_KEY, "status = 'refused', activated_at = NULL"),
                Case.violates("payments.wallet_keys.wallet_keys_refused", "an active key with a refusal")
                        .update("payments.wallet_keys", ACTIVE_KEY, "refusal = 'taken'"),
                Case.violates("payments.wallet_keys.wallet_keys_refused", "an active key with an instant of refusal")
                        .update("payments.wallet_keys", ACTIVE_KEY, "refused_at = now()"),
                Case.violates("payments.wallet_keys.wallet_keys_status_known", "a status that does not exist")
                        .update("payments.wallet_keys", ACTIVE_KEY, "status = 'bogus', activated_at = NULL"),
                Case.violates("payments.wallet_keys.wallet_keys_type_known", "a type that does not exist")
                        .update("payments.wallet_keys", ACTIVE_KEY, "key_type = 'bogus'"),
                Case.violates("payments.wallet_keys.wallet_keys_value_format", "a mobile number not starting with 3")
                        .update("payments.wallet_keys", ACTIVE_KEY, "key_value = '2003690077'"),
                Case.violates("payments.wallet_keys.wallet_keys_value_format", "an email in capitals")
                        .update("payments.wallet_keys", CANCELLED_KEY, "key_value = upper(key_value)"),
                Case.violates("payments.wallet_keys.wallet_keys_value_format", "an email of 65 characters")
                        .update("payments.wallet_keys", CANCELLED_KEY, "key_value = repeat('e', 58) || '@a.test'"),
                Case.accepts("payments.wallet_keys.wallet_keys_value_format", "an email of 64 characters, as a new key")
                        .copy(
                                "payments.wallet_keys",
                                ACTIVE_KEY,
                                "id",
                                "pg_temp.id_like(id)",
                                "status",
                                "'pending'",
                                "activated_at",
                                "NULL",
                                "key_type",
                                "'email'",
                                "key_value",
                                "repeat('e', 57) || '@a.test'"),
                Case.violates("payments.wallet_keys.wallet_keys_wallet_fk", "a key of a wallet that does not exist")
                        .update("payments.wallet_keys", ACTIVE_KEY, "wallet_id = uuidv7()"),
                Case.violates("payments.wallet_keys.wallet_keys_live", "a live key registered again")
                        .copy(
                                "payments.wallet_keys",
                                ACTIVE_KEY,
                                "id",
                                "pg_temp.id_like(id)",
                                "status",
                                "'pending'",
                                "activated_at",
                                "NULL"),
                pendingKey(Case.accepts(
                        "payments.wallet_keys.wallet_keys_live", "a cancelled key's value, registered again")),
                Case.violates("payments.wallet_keys.wallet_keys_keep", "a key's request changed")
                        .update("payments.wallet_keys", ACTIVE_KEY, "request_key = 'another-request'")
                        .saying("only these columns may change")
                        .state("23001"),
                pendingKey(Case.violates("payments.wallet_keys.wallet_keys_keep", "a key nothing names deleted"))
                        .delete("payments.wallet_keys", PENDING_KEY)
                        .saying("are never deleted")
                        .state("23001"),
                Case.violates("payments.wallet_keys.wallet_keys_move_once", "a key registered already active")
                        .copy(
                                "payments.wallet_keys",
                                ACTIVE_KEY,
                                "id",
                                "pg_temp.id_like(id)",
                                "key_type",
                                "'alphanumeric'",
                                "key_value",
                                "'@casekey01'")
                        .saying("every key is born pending")
                        .state("23514"),
                Case.violates("payments.wallet_keys.wallet_keys_move_once", "a cancelled key made active again")
                        .update(
                                "payments.wallet_keys",
                                CANCELLED_KEY,
                                "status = 'active', cancel_requested_at = NULL, "
                                        + "cancelled_by = NULL, cancelled_at = NULL")
                        .saying("cannot become")
                        .state("23001"),
                Case.violates("payments.wallet_keys.wallet_keys_move_once", "an active key cancelled in one step")
                        .update(
                                "payments.wallet_keys",
                                ACTIVE_KEY,
                                "status = 'cancelled', "
                                        + "cancel_requested_at = now(), cancelled_by = created_by, cancelled_at = now()")
                        .saying("cannot become")
                        .state("23001"),
                Case.accepts("payments.wallet_keys.wallet_keys_move_once", "an active key asked to be cancelled")
                        .update(
                                "payments.wallet_keys",
                                ACTIVE_KEY,
                                "status = 'cancelling', " + "cancel_requested_at = now(), cancelled_by = created_by"),
                Case.violates("payments.wallet_keys.wallet_keys_set_once", "an activation moved")
                        .update("payments.wallet_keys", ACTIVE_KEY, "activated_at = activated_at + interval '1 second'")
                        .saying("is set once and never changes")
                        .state("23001"),
                refusedKey(Case.violates("payments.wallet_keys.wallet_keys_set_once", "a refusal changed"))
                        .update("payments.wallet_keys", REFUSED_KEY, "refusal = 'no_answer'")
                        .saying("is set once and never changes")
                        .state("23001"),
                refusedKey(Case.violates("payments.wallet_keys.wallet_keys_set_once", "an instant of refusal moved"))
                        .update("payments.wallet_keys", REFUSED_KEY, "refused_at = refused_at + interval '1 second'")
                        .saying("is set once and never changes")
                        .state("23001"),
                pendingKey(Case.accepts("payments.wallet_keys.wallet_keys_set_once", "a pending key activated"))
                        .update("payments.wallet_keys", PENDING_KEY, "status = 'active', activated_at = now()"),
                Case.violates("payments.wallet_keys.wallet_keys_no_truncate", "the keys truncated")
                        .truncate("payments.wallet_keys")
                        .saying("payments.wallet_keys is never truncated")
                        .state("23001"),
                Case.violates("payments.incoming_payments.incoming_payments_accepted_shape", "a completed payment of 0")
                        .update("payments.incoming_payments", COMPLETED, "amount = 0"),
                Case.violates("payments.incoming_payments.incoming_payments_accepted_shape", "completed in dollars")
                        .update("payments.incoming_payments", COMPLETED, "currency = 'USD'"),
                Case.violates("payments.incoming_payments.incoming_payments_accepted_shape", "completed with no amount")
                        .update("payments.incoming_payments", COMPLETED, "amount = NULL"),
                received(
                        Case.accepts(
                                "payments.incoming_payments.incoming_payments_accepted_shape",
                                "a payment received with no amount and no wallet"),
                        "amount",
                        "NULL",
                        "wallet_id",
                        "NULL",
                        "account_id",
                        "NULL"),
                Case.violates(
                                "payments.incoming_payments.incoming_payments_available_where_credited",
                                "a failed payment made available")
                        .update("payments.incoming_payments", FAILED, "available_at = now()"),
                Case.violates(
                                "payments.incoming_payments.incoming_payments_available_where_credited",
                                "money available before it was settled")
                        .update(
                                "payments.incoming_payments",
                                COMPLETED,
                                "available_at = settled_at - interval '1 second'"),
                Case.violates("payments.incoming_payments.incoming_payments_decided", "completed but never decided")
                        .update("payments.incoming_payments", COMPLETED, "decided_at = NULL"),
                received(
                        Case.violates(
                                "payments.incoming_payments.incoming_payments_decided", "received but already decided"),
                        "decided_at",
                        "decided_at"),
                Case.violates("payments.incoming_payments.incoming_payments_entry", "completed with no entry")
                        .update("payments.incoming_payments", COMPLETED, "entry_id = NULL"),
                Case.violates("payments.incoming_payments.incoming_payments_entry", "a failed payment with an entry")
                        .update(
                                "payments.incoming_payments",
                                FAILED,
                                "entry_id = (SELECT entry_id " + "FROM payments.incoming_payments WHERE " + COMPLETED
                                        + ")"),
                Case.violates("payments.incoming_payments.incoming_payments_entry_fk", "an entry from no payment")
                        .update("payments.incoming_payments", COMPLETED, "entry_id = ${manualEntry}"),
                Case.violates("payments.incoming_payments.incoming_payments_entry_fk", "the entry of another payment")
                        .update(
                                "payments.incoming_payments",
                                COMPLETED,
                                "entry_id = (SELECT entry_id " + "FROM payments.incoming_payments WHERE " + RELEASED
                                        + ")"),
                Case.violates("payments.incoming_payments.incoming_payments_failed", "failed with no instant of it")
                        .update("payments.incoming_payments", FAILED, "failed_at = NULL"),
                Case.violates("payments.incoming_payments.incoming_payments_failed", "a completed payment that failed")
                        .update("payments.incoming_payments", COMPLETED, "failed_at = settled_at"),
                Case.violates("payments.incoming_payments.incoming_payments_in_order", "decided before it was received")
                        .update(
                                "payments.incoming_payments",
                                COMPLETED,
                                "decided_at = received_at - interval '1 second'"),
                Case.violates("payments.incoming_payments.incoming_payments_in_order", "settled before it was decided")
                        .update(
                                "payments.incoming_payments",
                                COMPLETED,
                                "settled_at = decided_at - interval '1 second'"),
                Case.violates("payments.incoming_payments.incoming_payments_in_order", "returned before it was settled")
                        .update(
                                "payments.incoming_payments",
                                RETURNED,
                                "returned_at = settled_at - interval '1 second'"),
                Case.violates("payments.incoming_payments.incoming_payments_rail_unique", "one rail transaction twice")
                        .copy("payments.incoming_payments", COMPLETED, "id", "pg_temp.id_like(id)"),
                Case.violates("payments.incoming_payments.incoming_payments_reason_known", "an unknown reason")
                        .update("payments.incoming_payments", FAILED, "reason = 'XX99'"),
                Case.violates(
                                "payments.incoming_payments.incoming_payments_reason_where_refused",
                                "a completed payment with a reason")
                        .update("payments.incoming_payments", COMPLETED, "reason = 'AC04'"),
                Case.violates(
                                "payments.incoming_payments.incoming_payments_reason_where_refused",
                                "a failed payment with no reason")
                        .update("payments.incoming_payments", FAILED, "reason = NULL"),
                Case.violates(
                                "payments.incoming_payments.incoming_payments_received_at_is_id_time",
                                "received before its identifier")
                        .update(
                                "payments.incoming_payments",
                                COMPLETED,
                                "received_at = received_at - interval '1 second'"),
                Case.violates(
                                "payments.incoming_payments.incoming_payments_received_at_is_id_time",
                                "an identifier of version 4")
                        .copy("payments.incoming_payments", COMPLETED, "id", VERSION_4),
                Case.violates("payments.incoming_payments.incoming_payments_release_hold_fk", "a hold from no payment")
                        .update("payments.incoming_payments", RELEASED, "release_hold_id = ${activeHold}"),
                Case.violates("payments.incoming_payments.incoming_payments_release_hold_fk", "another payment's hold")
                        .update(
                                "payments.incoming_payments",
                                COMPLETED,
                                "release_hold_id = (SELECT release_hold_id " + "FROM payments.incoming_payments WHERE "
                                        + RELEASED + ")"),
                Case.violates(
                                "payments.incoming_payments.incoming_payments_release_hold_where_credited",
                                "a failed payment with a release hold")
                        .update("payments.incoming_payments", FAILED, "release_hold_id = ${activeHold}"),
                Case.violates(
                                "payments.incoming_payments.incoming_payments_release_hold_where_credited",
                                "a release hold with no instant of release")
                        .update("payments.incoming_payments", RELEASED, "available_at = NULL"),
                Case.violates("payments.incoming_payments.incoming_payments_return_key", "the key returns name, twice")
                        .without("payments.incoming_payments", "incoming_payments_pkey")
                        .copy(
                                "payments.incoming_payments",
                                COMPLETED,
                                "rail_transaction_id",
                                "rail_transaction_id || '-2'"),
                Case.violates("payments.incoming_payments.incoming_payments_returned", "returned with no instant of it")
                        .update("payments.incoming_payments", RETURNED, "returned_at = NULL"),
                Case.violates("payments.incoming_payments.incoming_payments_returned", "completed but returned")
                        .update("payments.incoming_payments", COMPLETED, "returned_at = settled_at"),
                Case.violates("payments.incoming_payments.incoming_payments_settled", "completed but never settled")
                        .update("payments.incoming_payments", COMPLETED, "settled_at = NULL"),
                Case.violates("payments.incoming_payments.incoming_payments_settled", "a failed payment settled")
                        .update("payments.incoming_payments", FAILED, "settled_at = failed_at"),
                Case.violates("payments.incoming_payments.incoming_payments_status_known", "an unknown status")
                        .update(
                                "payments.incoming_payments",
                                FAILED,
                                "status = 'bogus', failed_at = NULL, reason = NULL"),
                Case.violates("payments.incoming_payments.incoming_payments_wallet_fk", "a wallet that does not exist")
                        .update("payments.incoming_payments", COMPLETED, "wallet_id = uuidv7()"),
                Case.violates("payments.incoming_payments.incoming_payments_keep", "a payer's name changed")
                        .update("payments.incoming_payments", COMPLETED, "debtor_name = 'Another payer'")
                        .saying("only these columns may change")
                        .state("23001"),
                received(Case.violates(
                                "payments.incoming_payments.incoming_payments_keep", "a payment nothing names deleted"))
                        .delete("payments.incoming_payments", BORN)
                        .saying("are never deleted")
                        .state("23001"),
                Case.violates("payments.incoming_payments.incoming_payments_move_once", "a payment that arrives failed")
                        .copy(
                                "payments.incoming_payments",
                                FAILED,
                                "id",
                                "pg_temp.id_like(id)",
                                "rail_transaction_id",
                                BORN_TRANSACTION)
                        .saying("every payment is born received")
                        .state("23514"),
                Case.violates("payments.incoming_payments.incoming_payments_move_once", "a failed payment accepted")
                        .update(
                                "payments.incoming_payments",
                                FAILED,
                                "status = 'accepted', failed_at = NULL, reason = NULL")
                        .saying("cannot become")
                        .state("23001"),
                Case.violates("payments.incoming_payments.incoming_payments_move_once", "a decision moved later")
                        .update(
                                "payments.incoming_payments",
                                COMPLETED,
                                "status = 'returned', "
                                        + "returned_at = settled_at + interval '1 second', "
                                        + "decided_at = decided_at + interval '1 millisecond'")
                        .saying("keeps what each of its steps set")
                        .state("23001"),
                Case.violates("payments.incoming_payments.incoming_payments_move_once", "returned with no return")
                        .update(
                                "payments.incoming_payments",
                                COMPLETED,
                                "status = 'returned', " + "returned_at = settled_at + interval '1 second'")
                        .saying("is returned only by a completed return")
                        .state("23514"),
                Case.violates("payments.incoming_payments.incoming_payments_no_truncate", "the payments truncated")
                        .truncate("payments.incoming_payments")
                        .saying("payments.incoming_payments is never truncated")
                        .state("23001"),
                Case.violates("payments.payment_returns.payment_returns_amount_range", "a return of zero")
                        .update("payments.payment_returns", HELD_RETURN, "amount = 0"),
                Case.violates("payments.payment_returns.payment_returns_amount_range", "a return above the limit")
                        .update("payments.payment_returns", HELD_RETURN, "amount = 1000000000000000"),
                Case.violates("payments.payment_returns.payment_returns_charges_entry", "charges with no entry")
                        .update("payments.payment_returns", HELD_RETURN, "charges_amount = 1000"),
                Case.violates("payments.payment_returns.payment_returns_charges_entry", "an entry of no charges")
                        .update("payments.payment_returns", HELD_RETURN, "charges_entry_id = ${manualEntry}"),
                Case.violates("payments.payment_returns.payment_returns_charges_entry_fk", "an entry from no return")
                        .update(
                                "payments.payment_returns",
                                HELD_RETURN,
                                "charges_amount = 1000, charges_entry_id = ${manualEntry}"),
                Case.violates("payments.payment_returns.payment_returns_charges_range", "charges below zero")
                        .update("payments.payment_returns", HELD_RETURN, "charges_amount = -1"),
                Case.violates("payments.payment_returns.payment_returns_charges_range", "an unapplied one with charges")
                        .update(
                                "payments.payment_returns",
                                UNAPPLIED_RETURN,
                                "charges_amount = 1, charges_entry_id = ${manualEntry}"),
                Case.violates("payments.payment_returns.payment_returns_currency", "a return in USD")
                        .update("payments.payment_returns", HELD_RETURN, "currency = 'USD'"),
                Case.violates("payments.payment_returns.payment_returns_entry", "a completed return with no entry")
                        .update("payments.payment_returns", HELD_RETURN, "entry_id = NULL"),
                Case.violates("payments.payment_returns.payment_returns_entry", "an unapplied return with no entry")
                        .update("payments.payment_returns", UNAPPLIED_RETURN, "entry_id = NULL"),
                Case.violates("payments.payment_returns.payment_returns_entry_fk", "an entry that comes from no hold")
                        .update("payments.payment_returns", HELD_RETURN, "entry_id = ${manualEntry}"),
                Case.violates("payments.payment_returns.payment_returns_entry_fk", "the entry of another return")
                        .update(
                                "payments.payment_returns",
                                UNAPPLIED_RETURN,
                                "entry_id = (SELECT entry_id " + "FROM payments.payment_returns WHERE " + HELD_RETURN
                                        + ")"),
                Case.violates("payments.payment_returns.payment_returns_from_status_known", "an unknown origin status")
                        .update("payments.payment_returns", HELD_RETURN, "from_status = 'bogus'"),
                Case.violates("payments.payment_returns.payment_returns_hold_fk", "a hold that comes from no return")
                        .update(
                                "payments.payment_returns",
                                HELD_RETURN,
                                "status = 'pending', resolved_at = NULL, "
                                        + "entry_id = NULL, hold_id = ${activeHold}"),
                Case.violates("payments.payment_returns.payment_returns_hold_where_held", "a wallet's net held nowhere")
                        .update("payments.payment_returns", HELD_RETURN, "hold_id = NULL, entry_id = NULL"),
                Case.violates("payments.payment_returns.payment_returns_hold_where_held", "an unapplied return held")
                        .update("payments.payment_returns", UNAPPLIED_RETURN, "hold_id = ${activeHold}"),
                Case.violates("payments.payment_returns.payment_returns_message_unique", "one rail message twice")
                        .copy("payments.payment_returns", HELD_RETURN, "id", "pg_temp.id_like(id)"),
                Case.violates("payments.payment_returns.payment_returns_one_live", "a second live return of a payment")
                        .copy(
                                "payments.payment_returns",
                                HELD_RETURN,
                                "id",
                                "pg_temp.id_like(id)",
                                "rail_message_id",
                                "rail_message_id || '-2'"),
                Case.violates("payments.payment_returns.payment_returns_payment_fk", "a payment that does not exist")
                        .update("payments.payment_returns", HELD_RETURN, "payment_id = uuidv7()"),
                Case.violates("payments.payment_returns.payment_returns_reason_known", "a reason that does not exist")
                        .update("payments.payment_returns", HELD_RETURN, "reason = 'bogus'"),
                Case.violates("payments.payment_returns.payment_returns_rejection", "completed with a rejection")
                        .update("payments.payment_returns", HELD_RETURN, "rejection_reason = 'AC04'"),
                Case.violates(
                                "payments.payment_returns.payment_returns_rejection_reason_known",
                                "a rejection for an unknown reason")
                        .update(
                                "payments.payment_returns",
                                HELD_RETURN,
                                "status = 'rejected', rejection_reason = 'XX99', entry_id = NULL"),
                Case.violates(
                                "payments.payment_returns.payment_returns_requested_at_is_id_time",
                                "requested before its identifier")
                        .update(
                                "payments.payment_returns",
                                HELD_RETURN,
                                "requested_at = requested_at - interval '1 second'"),
                Case.violates(
                                "payments.payment_returns.payment_returns_requested_at_is_id_time",
                                "an identifier of version 4")
                        .copy("payments.payment_returns", HELD_RETURN, "id", VERSION_4),
                Case.violates("payments.payment_returns.payment_returns_resolution", "completed but never resolved")
                        .update("payments.payment_returns", HELD_RETURN, "resolved_at = NULL"),
                Case.violates("payments.payment_returns.payment_returns_resolution", "resolved before it was asked for")
                        .update(
                                "payments.payment_returns",
                                HELD_RETURN,
                                "resolved_at = requested_at - interval '1 second'"),
                Case.violates("payments.payment_returns.payment_returns_status_known", "an unknown status")
                        .update("payments.payment_returns", HELD_RETURN, "status = 'bogus', entry_id = NULL"),
                Case.violates("payments.payment_returns.payment_returns_keep", "a return's reason changed")
                        .update("payments.payment_returns", HELD_RETURN, "reason = 'other'")
                        .saying("only these columns may change")
                        .state("23001"),
                pendingReturn(
                                Case.violates(
                                        "payments.payment_returns.payment_returns_keep",
                                        "a return nothing names deleted"),
                                "${customerPayment}")
                        .delete("payments.payment_returns", "id = " + NEW_RETURN)
                        .saying("are never deleted")
                        .state("23001"),
                Case.violates("payments.payment_returns.payment_returns_resolve_once", "a return asked for as rejected")
                        .copy(
                                "payments.payment_returns",
                                UNAPPLIED_RETURN,
                                "id",
                                "pg_temp.id_like(id)",
                                "rail_message_id",
                                "rail_message_id || '-2'",
                                "status",
                                "'rejected'",
                                "rejection_reason",
                                "'AC04'",
                                "entry_id",
                                "NULL")
                        .saying("every return is born pending")
                        .state("23514"),
                Case.violates("payments.payment_returns.payment_returns_resolve_once", "a completed return rejected")
                        .update(
                                "payments.payment_returns",
                                HELD_RETURN,
                                "status = 'rejected', rejection_reason = 'AC04', entry_id = NULL")
                        .saying("cannot become")
                        .state("23001"),
                pendingReturn(
                                Case.violates(
                                        "payments.payment_returns.payment_returns_without_refunds",
                                        "a whole return of a refunded payment"),
                                "${merchantPayment}")
                        .saying("has refunds")
                        .state("23514"),
                pendingReturn(
                        Case.accepts(
                                "payments.payment_returns.payment_returns_without_refunds",
                                "a whole return of a payment with no refunds"),
                        "${customerPayment}"),
                Case.violates(
                                "payments.payment_returns.payment_returns_payment_returned",
                                "completed while its payment is not returned")
                        .without("payments.payment_returns", "payment_returns_pkey")
                        .copy(
                                "payments.payment_returns",
                                UNAPPLIED_RETURN,
                                "payment_id",
                                "${customerPayment}",
                                "rail_message_id",
                                "rail_message_id || '-2'",
                                "status",
                                "'pending'",
                                "resolved_at",
                                "NULL",
                                "entry_id",
                                "NULL")
                        .update(
                                "payments.payment_returns",
                                "payment_id = ${customerPayment}",
                                "status = 'completed', resolved_at = requested_at, entry_id = (SELECT entry_id "
                                        + "FROM payments.payment_returns WHERE " + UNAPPLIED_RETURN + ")")
                        .deferred()
                        .state("23514"),
                Case.violates("payments.payment_returns.payment_returns_no_truncate", "the returns truncated")
                        .truncate("payments.payment_returns")
                        .saying("payments.payment_returns is never truncated")
                        .state("23001"),
                Case.violates("payments.payment_refunds.payment_refunds_amount_range", "a refund of zero")
                        .update("payments.payment_refunds", REFUND, "amount = 0"),
                Case.violates("payments.payment_refunds.payment_refunds_amount_range", "a refund above the limit")
                        .update("payments.payment_refunds", REFUND, "amount = 1000000000000000"),
                Case.violates("payments.payment_refunds.payment_refunds_currency", "a refund in USD")
                        .update("payments.payment_refunds", REFUND, "currency = 'USD'"),
                Case.violates("payments.payment_refunds.payment_refunds_entry", "a completed refund with no entry")
                        .update("payments.payment_refunds", REFUND, "entry_id = NULL"),
                Case.violates("payments.payment_refunds.payment_refunds_entry_fk", "an entry that comes from no hold")
                        .update("payments.payment_refunds", REFUND, "entry_id = ${manualEntry}"),
                Case.violates("payments.payment_refunds.payment_refunds_entry_fk", "the capture of another hold")
                        .update(
                                "payments.payment_refunds",
                                REFUND,
                                "entry_id = (SELECT capture_entry_id "
                                        + "FROM ledger.holds WHERE id = ${capturedHold})"),
                Case.violates("payments.payment_refunds.payment_refunds_hold_fk", "a hold that comes from no refund")
                        .update(
                                "payments.payment_refunds",
                                REFUND,
                                "status = 'pending', resolved_at = NULL, "
                                        + "entry_id = NULL, hold_id = ${activeHold}"),
                Case.violates("payments.payment_refunds.payment_refunds_message_unique", "one rail message twice")
                        .copy("payments.payment_refunds", REFUND, "id", "pg_temp.id_like(id)"),
                Case.violates("payments.payment_refunds.payment_refunds_payment_fk", "a payment that does not exist")
                        .update("payments.payment_refunds", REFUND, "payment_id = uuidv7()"),
                Case.violates("payments.payment_refunds.payment_refunds_reason_known", "a reason that does not exist")
                        .update("payments.payment_refunds", REFUND, "reason = 'bogus'"),
                Case.violates("payments.payment_refunds.payment_refunds_rejection", "completed with a rejection")
                        .update("payments.payment_refunds", REFUND, "rejection_reason = 'AC04'"),
                Case.violates(
                                "payments.payment_refunds.payment_refunds_rejection_reason_known",
                                "a rejection for an unknown reason")
                        .update(
                                "payments.payment_refunds",
                                REFUND,
                                "status = 'rejected', rejection_reason = 'XX99', entry_id = NULL"),
                Case.violates(
                                "payments.payment_refunds.payment_refunds_requested_at_is_id_time",
                                "requested before its identifier")
                        .update(
                                "payments.payment_refunds",
                                REFUND,
                                "requested_at = requested_at - interval '1 second'"),
                Case.violates(
                                "payments.payment_refunds.payment_refunds_requested_at_is_id_time",
                                "an identifier of version 4")
                        .copy("payments.payment_refunds", REFUND, "id", VERSION_4),
                Case.violates("payments.payment_refunds.payment_refunds_resolution", "completed but never resolved")
                        .update("payments.payment_refunds", REFUND, "resolved_at = NULL"),
                Case.violates("payments.payment_refunds.payment_refunds_resolution", "resolved before it was asked for")
                        .update("payments.payment_refunds", REFUND, "resolved_at = requested_at - interval '1 second'"),
                Case.violates("payments.payment_refunds.payment_refunds_status_known", "an unknown status")
                        .update("payments.payment_refunds", REFUND, "status = 'bogus', entry_id = NULL"),
                Case.violates("payments.payment_refunds.payment_refunds_keep", "a refund's reason changed")
                        .update("payments.payment_refunds", REFUND, "reason = 'other'")
                        .saying("only these columns may change")
                        .state("23001"),
                pendingRefund(
                                Case.violates(
                                        "payments.payment_refunds.payment_refunds_keep",
                                        "a refund nothing names deleted"),
                                "${merchantPayment}",
                                "1000")
                        .delete("payments.payment_refunds", "id = " + NEW_REFUND)
                        .saying("are never deleted")
                        .state("23001"),
                refundHold(Case.violates(
                                "payments.payment_refunds.payment_refunds_resolve_once",
                                "a refund asked for as rejected"))
                        .copy(
                                "payments.payment_refunds",
                                REFUND,
                                "id",
                                NEW_REFUND,
                                "rail_message_id",
                                "'refund-of-the-case'",
                                "requested_at",
                                at(NEW_REFUND),
                                "resolved_at",
                                at(NEW_REFUND),
                                "status",
                                "'rejected'",
                                "rejection_reason",
                                "'AC04'",
                                "hold_id",
                                NEW_HOLD,
                                "entry_id",
                                "NULL")
                        .saying("every refund is born pending")
                        .state("23514"),
                Case.violates("payments.payment_refunds.payment_refunds_resolve_once", "a completed refund rejected")
                        .update(
                                "payments.payment_refunds",
                                REFUND,
                                "status = 'rejected', rejection_reason = 'AC04', entry_id = NULL")
                        .saying("cannot become")
                        .state("23001"),
                pendingRefund(
                                Case.violates(
                                        "payments.payment_refunds.payment_refunds_within_amount",
                                        "a refund of a failed payment"),
                                "${failedPayment}",
                                "1000")
                        .saying("only a completed payment is refunded")
                        .state("23514"),
                pendingRefund(
                                pendingReturn(
                                        Case.violates(
                                                "payments.payment_refunds.payment_refunds_within_amount",
                                                "a refund of a payment returned whole"),
                                        "${customerPayment}"),
                                "${customerPayment}",
                                "1000")
                        .saying("has a whole return")
                        .state("23514"),
                pendingRefund(
                                Case.violates(
                                        "payments.payment_refunds.payment_refunds_within_amount",
                                        "refunds adding up to more than the payment"),
                                "${merchantPayment}",
                                "900001")
                        .saying("more than its amount")
                        .state("23514"),
                pendingRefund(
                        Case.accepts(
                                "payments.payment_refunds.payment_refunds_within_amount",
                                "refunds adding up to the whole payment"),
                        "${merchantPayment}",
                        "900000"),
                Case.violates("payments.payment_refunds.payment_refunds_no_truncate", "the refunds truncated")
                        .truncate("payments.payment_refunds")
                        .saying("payments.payment_refunds is never truncated")
                        .state("23001"));
    }

    /** The rejected payment copied as a payment is born (received, nothing decided), with these columns set too. */
    private static Case received(Case tried, String... more) {
        List<String> sets = new ArrayList<>(List.of(
                "id",
                "pg_temp.id_like(id)",
                "rail_transaction_id",
                BORN_TRANSACTION,
                "status",
                "'received'",
                "decided_at",
                "NULL",
                "reason",
                "NULL"));
        sets.addAll(List.of(more));
        return tried.copy("payments.incoming_payments", REJECTED, sets.toArray(String[]::new));
    }

    /** A new key of the customer's wallet, pending, with the value of the cancelled one (no live key holds it). */
    private static Case pendingKey(Case tried) {
        return tried.copy(
                "payments.wallet_keys",
                CANCELLED_KEY,
                "id",
                "pg_temp.id_like(id)",
                "status",
                "'pending'",
                "activated_at",
                "NULL",
                "cancel_requested_at",
                "NULL",
                "cancelled_by",
                "NULL",
                "cancelled_at",
                "NULL");
    }

    /** That new key, refused by the rail because its value was taken. */
    private static Case refusedKey(Case tried) {
        return pendingKey(tried)
                .update(
                        "payments.wallet_keys",
                        PENDING_KEY,
                        "status = 'refused', refused_at = now(), refusal = 'taken'");
    }

    /** A hold on the customer's wallet that comes from the refund the case writes, as every refund's hold does. */
    private static Case refundHold(Case tried) {
        return tried.copy(
                "ledger.holds",
                "id = ${activeHold}",
                "id",
                NEW_HOLD,
                "created_at",
                at(NEW_HOLD),
                "expires_at",
                at(NEW_HOLD) + " + interval '1 day'",
                "origin_type",
                "'payment_refund'",
                "origin_id",
                NEW_REFUND);
    }

    /** A new refund of the payment, pending, of this amount, with its own hold. */
    private static Case pendingRefund(Case tried, String payment, String amount) {
        return refundHold(tried)
                .copy(
                        "payments.payment_refunds",
                        REFUND,
                        "id",
                        NEW_REFUND,
                        "payment_id",
                        payment,
                        "amount",
                        amount,
                        "status",
                        "'pending'",
                        "rail_message_id",
                        "'refund-of-the-case'",
                        "requested_at",
                        at(NEW_REFUND),
                        "resolved_at",
                        "NULL",
                        "hold_id",
                        NEW_HOLD,
                        "entry_id",
                        "NULL");
    }

    /** A new whole return of a payment, pending, whose amount all goes back as charges, so that it needs no hold. */
    private static Case pendingReturn(Case tried, String payment) {
        return tried.copy(
                "payments.payment_returns",
                HELD_RETURN,
                "id",
                NEW_RETURN,
                "payment_id",
                payment,
                "status",
                "'pending'",
                "rail_message_id",
                "'return-of-the-case'",
                "requested_at",
                at(NEW_RETURN),
                "resolved_at",
                "NULL",
                "hold_id",
                "NULL",
                "entry_id",
                "NULL",
                "charges_amount",
                "amount");
    }

    private static String at(String id) {
        return "uuid_extract_timestamp(" + id + ")";
    }
}
