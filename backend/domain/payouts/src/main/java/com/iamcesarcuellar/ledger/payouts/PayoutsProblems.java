package com.iamcesarcuellar.ledger.payouts;

import com.iamcesarcuellar.ledger.common.problem.ApiProblem;
import java.util.UUID;
import org.springframework.http.HttpStatus;

/**
 * The problems of payouts, their destinations and their batches. Each slug is documented in docs/api/problems.md.
 * Requesting a payout also reports the ledger's own problems: insufficient-funds when the wallet does not have the
 * amount available (money held by the release schedule or by any other hold does not count), and account-closed when
 * the wallet closed meanwhile.
 */
public final class PayoutsProblems {

    public static final String PAYOUT_NOT_FOUND = "payout-not-found";
    public static final String DESTINATION_NOT_FOUND = "payout-destination-not-found";
    public static final String BATCH_NOT_FOUND = "payout-batch-not-found";
    public static final String WALLET_TAKES_NO_PAYOUTS = "wallet-takes-no-payouts";
    public static final String DESTINATION_DOCUMENT_REQUIRED = "payout-destination-document-required";
    public static final String DESTINATION_INACTIVE = "payout-destination-inactive";
    public static final String DESTINATION_ALREADY_EXISTS = "payout-destination-already-exists";
    public static final String AMOUNT_OUT_OF_RANGE = "payout-amount-out-of-range";
    public static final String NOT_CANCELLABLE = "payout-not-cancellable";
    public static final String BANK_UNAVAILABLE = "bank-unavailable";
    /** The same type pricing answers for a withholding summary: one problem, documented once. */
    public static final String WALLET_NOT_A_MERCHANT = "wallet-not-a-merchant";

    /** Why a wallet takes no payouts: the {@code reason} member of wallet-takes-no-payouts. */
    public enum NoPayouts {
        CLOSED,
        CURRENCY;

        public String code() {
            return Codes.of(this);
        }
    }

    private PayoutsProblems() {}

    /** A settlement is of a merchant's wallet. */
    public static ApiProblem walletNotAMerchant(UUID walletId) {
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        WALLET_NOT_A_MERCHANT,
                        "Not a merchant's wallet",
                        "A settlement is of a merchant's wallet; this wallet is a customer's.")
                .with("walletId", walletId);
    }

    public static ApiProblem payoutNotFound() {
        return new ApiProblem(
                HttpStatus.NOT_FOUND,
                PAYOUT_NOT_FOUND,
                "Payout not found",
                "No payout with that identifier exists in this organization.");
    }

    public static ApiProblem destinationNotFound() {
        return new ApiProblem(
                HttpStatus.NOT_FOUND,
                DESTINATION_NOT_FOUND,
                "Destination not found",
                "No bank account with that identifier is a destination of this wallet.");
    }

    public static ApiProblem batchNotFound() {
        return new ApiProblem(
                HttpStatus.NOT_FOUND,
                BATCH_NOT_FOUND,
                "Batch not found",
                "No payout batch with that identifier exists in this organization.");
    }

    public static ApiProblem walletTakesNoPayouts(UUID walletId, NoPayouts reason) {
        String why =
                reason == NoPayouts.CLOSED ? "is closed" : "is not in COP, the only currency of payouts by bank batch";
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        WALLET_TAKES_NO_PAYOUTS,
                        "Wallet takes no payouts",
                        "The wallet " + why + ": only active wallets in COP add destinations and request payouts.")
                .with("walletId", walletId)
                .with("reason", reason.code());
    }

    public static ApiProblem destinationDocumentRequired(UUID walletId) {
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        DESTINATION_DOCUMENT_REQUIRED,
                        "Holder's document required",
                        "A destination carries the name and the identity document of the wallet's holder, and the holder has no "
                                + "document yet.")
                .with("walletId", walletId);
    }

    public static ApiProblem destinationInactive(UUID destinationId) {
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        DESTINATION_INACTIVE,
                        "Destination deactivated",
                        "That destination was deactivated and takes no more payouts.")
                .with("pointer", "#/destinationId")
                .with("destinationId", destinationId);
    }

    public static ApiProblem destinationAlreadyExists(UUID destinationId) {
        return new ApiProblem(
                        HttpStatus.CONFLICT,
                        DESTINATION_ALREADY_EXISTS,
                        "Destination already exists",
                        "That bank account is already an active destination of this wallet.")
                .with("destinationId", destinationId);
    }

    public static ApiProblem amountOutOfRange(long minimum, long maximum) {
        return new ApiProblem(
                        HttpStatus.UNPROCESSABLE_CONTENT,
                        AMOUNT_OUT_OF_RANGE,
                        "Amount out of range",
                        "A payout is from " + minimum + " to " + maximum + " minor units of COP.")
                .with("pointer", "#/amount")
                .with("minimum", minimum)
                .with("maximum", maximum);
    }

    public static ApiProblem notCancellable(UUID payoutId, PayoutStatus status) {
        return new ApiProblem(
                        HttpStatus.CONFLICT,
                        NOT_CANCELLABLE,
                        "Payout not cancellable",
                        "The payout is " + status.code() + ": a payout is cancelled only before a batch takes it.")
                .with("payoutId", payoutId)
                .with("payoutStatus", status.code());
    }

    /** The bank did not answer in time; nothing was changed. */
    public static ApiProblem bankUnavailable() {
        return new ApiProblem(
                HttpStatus.SERVICE_UNAVAILABLE,
                BANK_UNAVAILABLE,
                "Bank unavailable",
                "The bank did not answer. Nothing was changed; try again in a moment.");
    }
}
