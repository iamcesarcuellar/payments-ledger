package com.iamcesarcuellar.ledger.payments;

import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import java.util.UUID;
import org.springframework.http.HttpStatus;

/**
 * The problems of payments, keys and the rail's endpoints. Each slug is documented in docs/api/problems.md.
 * Returns also report the ledger's own problems: insufficient-available-funds when the wallet no longer has
 * the net it kept of the payment available, and account-takes-no-holds when its wallet closed.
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

    private PaymentsProblems() {
    }

    public static ApiProblem paymentNotFound() {
        return new ApiProblem(HttpStatus.NOT_FOUND, PAYMENT_NOT_FOUND,
                "Payment not found", "No payment with that identifier exists in this organization.");
    }

    /** Only a completed or an unapplied payment is returned; {@code paymentStatus} says where this one stands. */
    public static ApiProblem paymentNotReturnable(UUID paymentId, PaymentStatus status) {
        return new ApiProblem(HttpStatus.CONFLICT, PAYMENT_NOT_RETURNABLE, "Payment not returnable",
                "The payment is " + status.code() + ": only a completed or an unapplied payment is returned.")
                .with("paymentId", paymentId)
                .with("paymentStatus", status.code());
    }

    public static ApiProblem paymentAlreadyReturned(UUID paymentId) {
        return new ApiProblem(HttpStatus.CONFLICT, PAYMENT_ALREADY_RETURNED, "Payment already returned",
                "The payment was returned already; a payment is returned once.")
                .with("paymentId", paymentId);
    }

    public static ApiProblem paymentReturnInProgress(UUID paymentId, UUID returnId) {
        return new ApiProblem(HttpStatus.CONFLICT, PAYMENT_RETURN_IN_PROGRESS, "Return in progress",
                "A return of this payment is waiting for the rail's answer.")
                .with("paymentId", paymentId)
                .with("returnId", returnId);
    }

    public static ApiProblem paymentAmountOutOfRange(long maximum) {
        return new ApiProblem(HttpStatus.UNPROCESSABLE_CONTENT, PAYMENT_AMOUNT_OUT_OF_RANGE, "Amount out of range",
                "An instant payment is from 1 to " + maximum + " minor units of COP.")
                .with("pointer", "#/amount")
                .with("minimum", 1)
                .with("maximum", maximum);
    }

    public static ApiProblem keyNotFound() {
        return new ApiProblem(HttpStatus.NOT_FOUND, KEY_NOT_FOUND,
                "Key not found", "No payment key with that identifier exists on this wallet.");
    }

    public static ApiProblem walletTakesNoKeys(UUID walletId, NoKeys reason) {
        String why = reason == NoKeys.CLOSED ? "is closed" : "is not in COP, the only currency of the instant-payment rail";
        return new ApiProblem(HttpStatus.UNPROCESSABLE_CONTENT, WALLET_TAKES_NO_KEYS, "Wallet takes no keys",
                "The wallet " + why + ": only active wallets in COP take payment keys.")
                .with("walletId", walletId)
                .with("reason", reason.code());
    }

    public static ApiProblem keyTypeNotAllowed(KeyType type, TypeNotAllowed reason) {
        String why = reason == TypeNotAllowed.NO_DOCUMENT
                ? "the wallet's holder has no identity document yet"
                : "only merchants have a merchant code";
        return new ApiProblem(HttpStatus.UNPROCESSABLE_CONTENT, KEY_TYPE_NOT_ALLOWED, "Key type not allowed",
                "A " + type.code() + " key does not suit this wallet: " + why + ".")
                .with("pointer", "#/type")
                .with("keyType", type.code())
                .with("reason", reason.code());
    }

    public static ApiProblem keyValueInvalid(KeyType type) {
        String shape = type == KeyType.MOBILE
                ? "a Colombian mobile number is 10 digits that start with 3"
                : "an email address has one @ and a domain, and at most 64 characters";
        return new ApiProblem(HttpStatus.UNPROCESSABLE_CONTENT, KEY_VALUE_INVALID, "Key value not valid",
                "That value is not a valid " + type.code() + " key: " + shape + ".")
                .with("pointer", "#/value")
                .with("keyType", type.code());
    }

    /** The key belongs to another wallet: of this organization ({@code walletId}), or of another participant. */
    public static ApiProblem keyAlreadyRegistered(KeyType type, UUID walletId) {
        ApiProblem problem = new ApiProblem(HttpStatus.CONFLICT, KEY_ALREADY_REGISTERED, "Key already registered",
                "That " + type.code() + " key already belongs to " + (walletId == null
                        ? "another account in the rail's directory." : "another wallet of this organization."))
                .with("keyType", type.code());
        return walletId == null ? problem : problem.with("walletId", walletId);
    }

    public static ApiProblem keyRegistrationInProgress(UUID keyId) {
        return new ApiProblem(HttpStatus.CONFLICT, KEY_REGISTRATION_IN_PROGRESS, "Registration in progress",
                "That key is being registered by another request; try again in a minute.")
                .with("keyId", keyId);
    }

    public static ApiProblem keyNotActive(UUID keyId, KeyStatus status) {
        return new ApiProblem(HttpStatus.CONFLICT, KEY_NOT_ACTIVE, "Key not active",
                "The key is " + status.code() + ": only an active key is cancelled or shown in a QR code.")
                .with("keyId", keyId)
                .with("keyStatus", status.code());
    }

    /** The rail did not answer in time. What it did with the request is settled later by the worker. */
    public static ApiProblem railUnavailable() {
        return new ApiProblem(HttpStatus.SERVICE_UNAVAILABLE, RAIL_UNAVAILABLE, "Rail unavailable",
                "The instant-payment rail did not answer. Nothing was left half-done: the ledger completes or undoes "
                        + "the operation with the rail on its own. Try again in a moment.");
    }

    public static ApiProblem railSignatureInvalid() {
        return new ApiProblem(HttpStatus.UNAUTHORIZED, RAIL_SIGNATURE_INVALID, "Signature not valid",
                "The message carries no valid signature of a participant of this ledger, or it is older than the "
                        + "signature window allows.");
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
