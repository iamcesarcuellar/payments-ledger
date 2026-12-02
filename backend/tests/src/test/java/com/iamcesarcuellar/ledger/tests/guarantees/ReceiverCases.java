package com.iamcesarcuellar.ledger.tests.guarantees;

import java.util.List;

/** The guarantees of the simulator's receiver schema: the receivers of webhooks and what each one received. */
final class ReceiverCases {

    private static final String RECEIVER = "name = 'fixture-receiver'";
    private static final String RECEIVED = "id = '019b0000-0000-7000-8000-0000000000a1'";

    private ReceiverCases() {}

    static List<Case> cases() {
        return List.of(
                Case.violates("receiver.receivers.receivers_name_format", "a name with capitals")
                        .copy("receiver.receivers", RECEIVER, "name", "'Fixture-Receiver'"),
                Case.violates("receiver.receivers.receivers_name_format", "a name of 41 characters")
                        .copy("receiver.receivers", RECEIVER, "name", "repeat('r', 41)"),
                Case.violates("receiver.receivers.receivers_name_format", "a name that ends in a hyphen")
                        .copy("receiver.receivers", RECEIVER, "name", "'fixture-'"),
                Case.accepts("receiver.receivers.receivers_name_format", "names of 3 and 40 characters")
                        .copy("receiver.receivers", RECEIVER, "name", "'r-1'")
                        .copy("receiver.receivers", RECEIVER, "name", "repeat('r', 40)"),
                Case.violates("receiver.receivers.receivers_secret_complete", "a secret dropped with its date kept")
                        .update("receiver.receivers", RECEIVER, "secret = NULL"),
                Case.violates("receiver.receivers.receivers_secret_sealed", "a secret kept as it is")
                        .update("receiver.receivers", RECEIVER, "secret = 'whsec_' || repeat('s', 40)"),
                Case.accepts("receiver.receivers.receivers_secret_sealed", "a secret sealed again under another key")
                        .update("receiver.receivers", RECEIVER, "secret = 'v1.tests-2.' || repeat('A', 60)"),
                Case.violates("receiver.receivers.receivers_faults_range", "a negative count of failures")
                        .update("receiver.receivers", RECEIVER, "fail_next = -1"),
                Case.violates("receiver.receivers.receivers_faults_range", "1001 slow answers")
                        .update("receiver.receivers", RECEIVER, "slow_next = 1001"),
                Case.violates("receiver.receivers.receivers_faults_range", "a delay of zero seconds")
                        .update("receiver.receivers", RECEIVER, "slow_seconds = 0"),
                Case.violates("receiver.receivers.receivers_faults_range", "a delay of 121 seconds")
                        .update("receiver.receivers", RECEIVER, "slow_seconds = 121"),
                Case.accepts("receiver.receivers.receivers_faults_range", "faults at their limits")
                        .update(
                                "receiver.receivers",
                                RECEIVER,
                                "fail_next = 1000, slow_next = 1000, slow_seconds = 120")
                        .update("receiver.receivers", RECEIVER, "slow_seconds = 1"),
                Case.violates("receiver.received.received_delay_range", "a negative delay")
                        .copy("receiver.received", RECEIVED, "id", "uuidv7()", "delayed_ms", "-1"),
                Case.violates("receiver.received.received_status_range", "an answer of 99")
                        .copy("receiver.received", RECEIVED, "id", "uuidv7()", "answered_status", "99"),
                Case.violates("receiver.received.received_status_range", "an answer of 600")
                        .copy("receiver.received", RECEIVED, "id", "uuidv7()", "answered_status", "600"),
                Case.accepts("receiver.received.received_status_range", "answers of 100 and 599")
                        .copy("receiver.received", RECEIVED, "id", "uuidv7()", "answered_status", "100")
                        .copy("receiver.received", RECEIVED, "id", "uuidv7()", "answered_status", "599"),
                Case.violates("receiver.received.received_append_only", "a delivery changed")
                        .update("receiver.received", RECEIVED, "answered_status = 500")
                        .state("23001"),
                Case.violates("receiver.received.received_append_only", "a delivery deleted")
                        .delete("receiver.received", RECEIVED)
                        .state("23001"));
    }
}
