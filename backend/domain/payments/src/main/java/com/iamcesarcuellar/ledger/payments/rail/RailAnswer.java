package com.iamcesarcuellar.ledger.payments.rail;

import com.iamcesarcuellar.ledger.payments.StatusReason;
import java.time.Instant;

/**
 * How the rail says an operation ended: settled (with the instant it settled), rejected (with the reason),
 * still pending, unknown to the rail, or no answer at all.
 */
public record RailAnswer(Outcome outcome, StatusReason reason, Instant settledAt) {

    public enum Outcome {
        SETTLED,
        REJECTED,
        PENDING,
        NOT_FOUND,
        NO_ANSWER
    }

    public static RailAnswer settled(Instant at) {
        return new RailAnswer(Outcome.SETTLED, null, at);
    }

    public static RailAnswer rejected(StatusReason reason) {
        return new RailAnswer(Outcome.REJECTED, reason, null);
    }

    public static RailAnswer of(Outcome outcome) {
        return new RailAnswer(outcome, null, null);
    }

    public boolean isFinal() {
        return outcome == Outcome.SETTLED || outcome == Outcome.REJECTED;
    }
}
