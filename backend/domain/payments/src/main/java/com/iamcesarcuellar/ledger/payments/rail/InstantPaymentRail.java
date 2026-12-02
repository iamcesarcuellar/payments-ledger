package com.iamcesarcuellar.ledger.payments.rail;

import com.iamcesarcuellar.ledger.payments.KeyType;
import java.util.UUID;

/**
 * The ledger's own view of the instant-payment rail, whatever the rail is. The only adapter is the simulator of
 * this repository ({@code rail.simulator}); nothing here knows its messages, its signatures or its addresses.
 * Every call goes over the network and may get no answer: callers never hold a database transaction open while
 * they wait (ADR 35), and an answer that never came is {@link RailAnswer.Outcome#NO_ANSWER}, never an exception.
 * What the rail sends the ledger arrives through {@link IncomingOrder} and {@link SettlementNotice}.
 */
public interface InstantPaymentRail {

    /**
     * Enrolls the organization as a participant, once, with the key it and the rail sign their messages with (ADR 174):
     * enrolling again with the same key answers the same participant; the rail refuses another key.
     */
    Enrollment enroll(UUID organizationId, String name, String signingKey);

    /** Registers a key in the rail's directory for an account of the participant; registering it again answers the same. */
    KeyRegistration registerKey(
            String participantId,
            KeyType type,
            String value,
            String accountReference,
            String holderName,
            boolean merchant);

    /** Takes the participant's key out of the directory; a key that is not there any more is cancelled already. */
    KeyRegistration cancelKey(String participantId, KeyType type, String value);

    /** Sends the return of a settled transfer, whole, and answers how the rail settled it. */
    RailAnswer sendReturn(String participantId, ReturnOrder order);

    /** Asks how a transfer delivered to the participant ended. */
    RailAnswer transferStatus(String participantId, String transactionId, String messageId);

    /** Asks how a return the participant sent ended; {@link RailAnswer.Outcome#NOT_FOUND} when the rail never got it. */
    RailAnswer returnStatus(String participantId, String returnMessageId);

    /** The answer to an enrollment; empty {@code participantId} when the rail did not answer. */
    record Enrollment(String participantId) {}

    /** What the directory did with a key. */
    record KeyRegistration(Result result) {

        public enum Result {
            /** The key is registered for the participant's account (for a cancellation: it is gone). */
            DONE,
            /** The key belongs to another account in the directory. */
            TAKEN,
            /** The rail did not answer: the key may or may not be in the directory. */
            NO_ANSWER
        }
    }
}
