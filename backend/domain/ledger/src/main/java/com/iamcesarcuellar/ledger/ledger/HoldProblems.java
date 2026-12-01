package com.iamcesarcuellar.ledger.ledger;

import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;

/**
 * The problems of holds. Each slug is documented in docs/api/problems.md. Holds also report some of the
 * ledger's own problems: unknown-account, currency-mismatch and amount-out-of-range when placed, and the
 * problems of an entry when a capture records one.
 */
public final class HoldProblems {

    public static final String HOLD_NOT_FOUND = "hold-not-found";
    public static final String ACCOUNT_TAKES_NO_HOLDS = "account-takes-no-holds";
    public static final String INSUFFICIENT_AVAILABLE_FUNDS = "insufficient-available-funds";
    public static final String HOLD_NOT_ACTIVE = "hold-not-active";
    public static final String HOLD_EXPIRED = "hold-expired";
    public static final String CAPTURE_EXCEEDS_HOLD = "capture-exceeds-hold";
    public static final String CAPTURE_DESTINATIONS_MISMATCH = "capture-destinations-mismatch";
    public static final String HOLD_EXPIRY_OUT_OF_RANGE = "hold-expiry-out-of-range";
    public static final String HOLD_FROM_OPERATION = "hold-from-operation";

    /** Why an account takes no holds: the {@code reason} member of account-takes-no-holds. */
    public enum NotHoldable {
        /** A group: only posting accounts hold money. */
        GROUP,
        /** Closed: nothing reaches it until it is reopened. */
        CLOSED,
        /** It may go negative, so nothing it holds could be kept apart. */
        NO_BALANCE_CONSTRAINT;

        public String code() {
            return Codes.of(this);
        }
    }

    private HoldProblems() {}

    public static ApiProblem holdNotFound() {
        return new ApiProblem(
                HttpStatus.NOT_FOUND,
                HOLD_NOT_FOUND,
                "Hold not found",
                "No hold with that identifier exists in this organization.");
    }

    public static ApiProblem accountTakesNoHolds(UUID accountId, String code, NotHoldable reason) {
        String why = switch (reason) {
            case GROUP -> "is a group: only posting accounts hold money";
            case CLOSED -> "is closed: nothing reaches it until it is reopened";
            case NO_BALANCE_CONSTRAINT -> "may go negative: only accounts that may not go negative take holds";
        };
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        ACCOUNT_TAKES_NO_HOLDS,
                        "Account takes no holds",
                        "Account " + code + " " + why + ".")
                .with("pointer", "#/accountId")
                .with("accountId", accountId)
                .with("reason", reason.code());
    }

    /** The hold asks for more than the account's available balance: its balance minus what it already holds. */
    public static ApiProblem insufficientAvailableFunds(UUID accountId, String code, String currency, long amount) {
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        INSUFFICIENT_AVAILABLE_FUNDS,
                        "Insufficient available funds",
                        "Account " + code + " does not have " + amount + " (minor units of " + currency
                                + ") available: its balance minus what it already holds is less.")
                .with("accountId", accountId)
                .with("currency", currency)
                .with("amount", amount);
    }

    /** The hold was resolved already; {@code holdStatus} says how (the member {@code status} is the HTTP status). */
    public static ApiProblem holdNotActive(UUID holdId, HoldStatus status) {
        return new ApiProblem(
                        HttpStatus.CONFLICT,
                        HOLD_NOT_ACTIVE,
                        "Hold not active",
                        "The hold is " + status.code() + " already; a hold is resolved once.")
                .with("holdId", holdId)
                .with("holdStatus", status.code());
    }

    /** The hold's expiry has come: it can no longer be captured, whether or not the worker has expired it yet. */
    public static ApiProblem holdExpired(UUID holdId, Instant expiresAt) {
        return new ApiProblem(
                        HttpStatus.CONFLICT,
                        HOLD_EXPIRED,
                        "Hold expired",
                        "The hold expired at " + expiresAt
                                + " and can no longer be captured; what it held is available again "
                                + "or will be within seconds.")
                .with("holdId", holdId)
                .with("expiresAt", expiresAt.toString());
    }

    public static ApiProblem captureExceedsHold(long requested, long held) {
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        CAPTURE_EXCEEDS_HOLD,
                        "Capture exceeds the hold",
                        "The capture asks for " + requested + " but the hold sets aside " + held
                                + " (minor units): a capture takes all of a hold or less.")
                .with("pointer", "#/amount")
                .with("amount", requested)
                .with("held", held);
    }

    public static ApiProblem captureDestinationsMismatch(long captured, long destinations) {
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        CAPTURE_DESTINATIONS_MISMATCH,
                        "Destinations do not add up to the capture",
                        "The destinations add up to " + destinations + " but the capture takes " + captured
                                + " (minor units): they differ by " + Math.abs(captured - destinations) + ".")
                .with("pointer", "#/destinations")
                .with("captured", captured)
                .with("destinations", destinations)
                .with("difference", destinations - captured);
    }

    /**
     * The hold comes from an operation (a return, a payment's release schedule): only the module that placed it
     * captures or releases it, and the worker still releases it at its expiry (ADR 57).
     */
    public static ApiProblem holdFromOperation(UUID holdId, Origin origin) {
        return new ApiProblem(
                        HttpStatus.CONFLICT,
                        HOLD_FROM_OPERATION,
                        "Hold resolved by its operation",
                        "The hold comes from an operation (" + origin.type()
                                + "), which captures or releases it; it is not "
                                + "resolved by hand. It is released at its expiry if nothing resolves it before.")
                .with("holdId", holdId)
                .with("originType", origin.type())
                .with("originId", origin.id());
    }

    public static ApiProblem holdExpiryOutOfRange() {
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        HOLD_EXPIRY_OUT_OF_RANGE,
                        "Expiry out of range",
                        "A hold lasts from " + Holds.MIN_EXPIRY.toSeconds() + " to " + Holds.MAX_EXPIRY.toSeconds()
                                + " seconds (1 minute to 30 days); without expiresIn it lasts "
                                + Holds.DEFAULT_EXPIRY.toSeconds() + " seconds (7 days).")
                .with("pointer", "#/expiresIn")
                .with("minimum", Holds.MIN_EXPIRY.toSeconds())
                .with("maximum", Holds.MAX_EXPIRY.toSeconds());
    }
}
