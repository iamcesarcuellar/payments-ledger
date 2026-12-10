package com.iamcesarcuellar.ledger.payments;

import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import java.util.UUID;
import org.springframework.http.HttpStatus;

/**
 * The problems of payments, refunds, keys and the rail's endpoints. Each slug is documented in docs/api/problems.md.
 * Returns and refunds also report the ledger's own problems: insufficient-available-funds when the wallet does not
 * have available what they take back (the net it kept, for a return; the amount, for a refund), and
 * account-takes-no-holds when its wallet closed.
 */
public final class PaymentsProblems {

    public static final String PAYMENT_NOT_FOUND = "payment-not-found";
    public static final String PAYMENT_NOT_RETURNABLE = "payment-not-returnable";
    public static final String PAYMENT_ALREADY_RETURNED = "payment-already-returned";
    public static final String PAYMENT_RETURN_IN_PROGRESS = "payment-return-in-progress";
    public static final String PAYMENT_AMOUNT_OUT_OF_RANGE = "payment-amount-out-of-range";
    public static final String KEY_NOT_FOUND = "key-not-found";
    public static final String WALLET_TAKES_NO_KEYS = "wallet-takes-no-keys";
    public static final String KEY_TYPE_NOT_ALLOWED = "key-type-not-allowed";
    public static final String KEY_VALUE_INVALID = "key-value-invalid";
    public static final String KEY_ALREADY_REGISTERED = "key-already-registered";
    public static final String KEY_REGISTRATION_IN_PROGRESS = "key-registration-in-progress";
    public static final String KEY_NOT_ACTIVE = "key-not-active";
    public static final String RAIL_UNAVAILABLE = "rail-unavailable";
    public static final String RAIL_SIGNATURE_INVALID = "rail-signature-invalid";
    public static final String RAIL_MESSAGE_INVALID = "rail-message-invalid";
    public static final String RAIL_MESSAGE_REJECTED = "rail-message-rejected";
    public static final String REFUND_NOT_FOUND = "refund-not-found";
    public static final String PAYMENT_NOT_REFUNDABLE = "payment-not-refundable";
    public static final String REFUND_EXCEEDS_PAYMENT = "refund-exceeds-payment";
    public static final String PAYMENT_HAS_REFUNDS = "payment-has-refunds";

    /** Why a payment is not refunded: the {@code reason} member of payment-not-refundable. */
    public enum NotRefundable {
        /** It was returned whole. */
        RETURNED,
        /** A whole return of it waits for the rail. */
        RETURN_IN_PROGRESS,
        /** It is not completed: its money never reached a wallet (unapplied, rejected, failed) or not yet. */
        NOT_COMPLETED;

        public String code() {
            return Codes.of(this);
        }
    }

    /** Why a wallet takes no keys: the {@code reason} member of wallet-takes-no-keys. */
    public enum NoKeys {
        CLOSED,
        CURRENCY;

        public String code() {
            return Codes.of(this);
        }
    }

    /** Why a key type does not suit a wallet: the {@code reason} member of key-type-not-allowed. */
    public enum TypeNotAllowed {
        NO_DOCUMENT,
        NOT_A_MERCHANT;

        public String code() {
            return Codes.of(this);
        }
    }

    private PaymentsProblems() {}

    public static ApiProblem paymentNotFound() {
        return new ApiProblem(
                HttpStatus.NOT_FOUND,
                PAYMENT_NOT_FOUND,
                "Payment not found",
                "No payment with that identifier exists in this organization.");
    }

    /** Only a completed or an unapplied payment is returned; {@code paymentStatus} says where this one stands. */
    public static ApiProblem paymentNotReturnable(UUID paymentId, PaymentStatus status) {
        return new ApiProblem(
                        HttpStatus.CONFLICT,
                        PAYMENT_NOT_RETURNABLE,
                        "Payment not returnable",
                        "The payment is " + status.code() + ": only a completed or an unapplied payment is returned.")
                .with("paymentId", paymentId)
                .with("paymentStatus", status.code());
    }

    public static ApiProblem paymentAlreadyReturned(UUID paymentId) {
        return new ApiProblem(
                        HttpStatus.CONFLICT,
                        PAYMENT_ALREADY_RETURNED,
                        "Payment already returned",
                        "The payment was returned already; a payment is returned once.")
                .with("paymentId", paymentId);
    }

    public static ApiProblem paymentReturnInProgress(UUID paymentId, UUID returnId) {
        return new ApiProblem(
                        HttpStatus.CONFLICT,
                        PAYMENT_RETURN_IN_PROGRESS,
                        "Return in progress",
                        "A return of this payment is waiting for the rail's answer.")
                .with("paymentId", paymentId)
                .with("returnId", returnId);
    }

    public static ApiProblem refundNotFound() {
        return new ApiProblem(
                HttpStatus.NOT_FOUND,
                REFUND_NOT_FOUND,
                "Refund not found",
                "No refund with that identifier exists for this payment.");
    }

    /** Only a completed payment, with no whole return pending or completed, is refunded. */
    public static ApiProblem paymentNotRefundable(UUID paymentId, NotRefundable reason) {
        String why = switch (reason) {
            case RETURNED -> "was returned whole";
            case RETURN_IN_PROGRESS -> "has a whole return waiting for the rail";
            case NOT_COMPLETED -> "is not completed: only money that reached a wallet is refunded";
        };
        return new ApiProblem(
                        HttpStatus.CONFLICT,
                        PAYMENT_NOT_REFUNDABLE,
                        "Payment not refundable",
                        "The payment " + why + ".")
                .with("paymentId", paymentId)
                .with("reason", reason.code());
    }

    /** The refunds pending and completed of a payment never add up to more than its amount. */
    public static ApiProblem refundExceedsPayment(UUID paymentId, long refundable) {
        return new ApiProblem(
                        HttpStatus.CONFLICT,
                        REFUND_EXCEEDS_PAYMENT,
                        "Refund exceeds the payment",
                        "With its refunds pending and completed, the payment has " + refundable
                                + " minor units left to refund.")
                .with("pointer", "#/amount")
                .with("paymentId", paymentId)
                .with("refundable", refundable);
    }

    /** A payment with refunds pending or completed is not returned whole. */
    public static ApiProblem paymentHasRefunds(UUID paymentId) {
        return new ApiProblem(
                        HttpStatus.CONFLICT,
                        PAYMENT_HAS_REFUNDS,
                        "Payment has refunds",
                        "The payment has refunds pending or completed; a payment is either refunded in parts or returned whole.")
                .with("paymentId", paymentId);
    }

    /** A QR code's amount, a query parameter, out of range: named as a parameter, not as a pointer into a body. */
    public static ApiProblem paymentAmountOutOfRange(long maximum) {
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        PAYMENT_AMOUNT_OUT_OF_RANGE,
                        "Amount out of range",
                        "An instant payment is from 1 to " + maximum + " minor units of COP.")
                .with("parameter", "amount")
                .with("minimum", 1)
                .with("maximum", maximum);
    }

    public static ApiProblem keyNotFound() {
        return new ApiProblem(
                HttpStatus.NOT_FOUND,
                KEY_NOT_FOUND,
                "Key not found",
                "No payment key with that identifier exists on this wallet.");
    }

    public static ApiProblem walletTakesNoKeys(UUID walletId, NoKeys reason) {
        String why =
                reason == NoKeys.CLOSED ? "is closed" : "is not in COP, the only currency of the instant-payment rail";
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        WALLET_TAKES_NO_KEYS,
                        "Wallet takes no keys",
                        "The wallet " + why + ": only active wallets in COP take payment keys.")
                .with("walletId", walletId)
                .with("reason", reason.code());
    }

    public static ApiProblem keyTypeNotAllowed(KeyType type, TypeNotAllowed reason) {
        String why = reason == TypeNotAllowed.NO_DOCUMENT
                ? "the wallet's holder has no identity document yet"
                : "only merchants have a merchant code";
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        KEY_TYPE_NOT_ALLOWED,
                        "Key type not allowed",
                        "A " + type.code() + " key does not suit this wallet: " + why + ".")
                .with("pointer", "#/type")
                .with("keyType", type.code())
                .with("reason", reason.code());
    }

    public static ApiProblem keyValueInvalid(KeyType type) {
        String shape = type == KeyType.MOBILE
                ? "a Colombian mobile number is 10 digits that start with 3"
                : "an email address has one @ and a domain, and at most 64 characters";
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        KEY_VALUE_INVALID,
                        "Key value not valid",
                        "That value is not a valid " + type.code() + " key: " + shape + ".")
                .with("pointer", "#/value")
                .with("keyType", type.code());
    }

    /**
     * The key is taken: by a wallet of this organization ({@code walletId}, which may be the wallet asking), or, with no
     * wallet, by an account of another participant in the rail's directory.
     */
    public static ApiProblem keyAlreadyRegistered(KeyType type, UUID walletId, UUID askingWalletId) {
        String holder = walletId == null
                ? "already belongs to another account in the rail's directory."
                : walletId.equals(askingWalletId)
                        ? "is already registered to this wallet."
                        : "already belongs to another wallet of this organization.";
        ApiProblem problem = new ApiProblem(
                        HttpStatus.CONFLICT,
                        KEY_ALREADY_REGISTERED,
                        "Key already registered",
                        "That " + type.code() + " key " + holder)
                .with("keyType", type.code());
        return walletId == null ? problem : problem.with("walletId", walletId);
    }

    /** A registration of the key on this wallet is pending: another request's, or this request's own, left waiting. */
    public static ApiProblem keyRegistrationInProgress(UUID keyId) {
        return new ApiProblem(
                        HttpStatus.CONFLICT,
                        KEY_REGISTRATION_IN_PROGRESS,
                        "Registration in progress",
                        "A registration of that key has not ended yet; try again in a minute.")
                .with("keyId", keyId);
    }

    public static ApiProblem keyNotActive(UUID keyId, KeyStatus status) {
        return new ApiProblem(
                        HttpStatus.CONFLICT,
                        KEY_NOT_ACTIVE,
                        "Key not active",
                        "The key is " + status.code() + ": only an active key is cancelled or shown in a QR code.")
                .with("keyId", keyId)
                .with("keyStatus", status.code());
    }

    /** A registration whose key was refused before it could activate it: by another request, or by the worker. */
    public static ApiProblem keyRefusedMeanwhile(UUID keyId, KeyStatus status) {
        return new ApiProblem(
                        HttpStatus.CONFLICT,
                        KEY_NOT_ACTIVE,
                        "Key not active",
                        "The key's registration ended before this request could finish it, and left the key "
                                + status.code() + "; register it again with a new Idempotency-Key.")
                .with("keyId", keyId)
                .with("keyStatus", status.code());
    }

    /** The rail did not answer in time. What it did with the request is settled later by the worker. */
    public static ApiProblem railUnavailable() {
        return new ApiProblem(
                HttpStatus.SERVICE_UNAVAILABLE,
                RAIL_UNAVAILABLE,
                "Rail unavailable",
                "The instant-payment rail did not answer. Nothing was left half-done: the ledger completes or undoes "
                        + "the operation with the rail on its own. Try again in a moment.");
    }

    /** A 401 of the rail's endpoints, whose challenge names the scheme they take: a participant's signature. */
    public static ApiProblem railSignatureInvalid() {
        return new ApiProblem(
                        HttpStatus.UNAUTHORIZED,
                        RAIL_SIGNATURE_INVALID,
                        "Signature not valid",
                        "The message carries no valid signature of a participant of this ledger, or it is older than "
                                + "the signature window allows.")
                .header("WWW-Authenticate", "Rail-Signature realm=\"rail\"");
    }

    public static ApiProblem railMessageInvalid(String detail) {
        return new ApiProblem(HttpStatus.BAD_REQUEST, RAIL_MESSAGE_INVALID, "Message not valid", detail);
    }

    /** A settlement notice the ledger refuses: {@code reason} is unknown_payment, not_accepted or contradicts_outcome. */
    public static ApiProblem railMessageRejected(String reason, String detail) {
        return new ApiProblem(HttpStatus.CONFLICT, RAIL_MESSAGE_REJECTED, "Message rejected", detail)
                .with("reason", reason);
    }
}
