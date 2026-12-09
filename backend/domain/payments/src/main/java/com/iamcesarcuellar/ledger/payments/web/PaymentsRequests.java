package com.iamcesarcuellar.ledger.payments.web;

import com.iamcesarcuellar.ledger.payments.KeyType;
import com.iamcesarcuellar.ledger.payments.RefundReason;
import com.iamcesarcuellar.ledger.payments.ReturnReason;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** Request bodies of the payments endpoints. */
public final class PaymentsRequests {

    private PaymentsRequests() {}

    /** The return of a payment, whole, and why. */
    public record ReturnPaymentRequest(
            @Schema(
                    description = "Why the payment goes back to its payer; it travels to the simulated rail with the"
                            + " return. `requested_by_holder`: the wallet's holder asked for it; `not_recognized`: the holder"
                            + " does not recognize the payment; `duplicate_payment`: the payer paid the same thing twice;"
                            + " `suspected_fraud`: the payment looks fraudulent; `wallet_closed`: the wallet was closed when"
                            + " the money arrived (an unapplied payment); `other`: another reason.")
            @NotNull
            ReturnReason reason) {}

    /** A refund of part or all of a payment: an amount in minor units of COP, and why. */
    public record RefundRequest(
            @Schema(
                    description =
                            "The amount that goes back to the payer, in the minor unit of its currency: from"
                                    + " 1 to what is left to refund, the payment's amount minus its pending and completed refunds.")
            @NotNull
            @Positive
            Long amount,

            @Schema(
                    description = "Why the organization refunds the payment; it travels to the simulated rail with"
                            + " the refund. `requested_by_payer`: the payer asked for it; `goods_returned`: the goods were"
                            + " returned; `order_cancelled`: the order was cancelled; `overpayment`: the payer paid too much;"
                            + " `other`: another reason.")
            @NotNull
            RefundReason reason) {}

    /**
     * A payment key for the wallet. {@code value} is given for mobile (a Colombian mobile number) and email keys
     * only: the ledger writes the others itself (the holder's document number, an alphanumeric identifier, a
     * merchant code).
     */
    public record RegisterKeyRequest(
            @Schema(
                    description = "The kind of key to register; the ledger writes the value of `document`,"
                            + " `alphanumeric` and `merchant_code` keys itself. `document`: the holder's identity document"
                            + " number; `mobile`: a mobile number, 10 digits that start with 3; `email`: an email address, in"
                            + " lower case; `alphanumeric`: @, up to ten letters or digits of the holder's name, and four"
                            + " random ones; `merchant_code`: 10 random digits, for a merchant's wallet only.")
            @NotNull
            KeyType type,

            @Schema(
                    description =
                            "The key's value, at most 254 characters: given for `mobile` and `email` keys, and"
                                    + " left out for the others, whose value the ledger writes. A mobile number is 10 digits that"
                                    + " start with 3, once spaces, parentheses, hyphens and a leading +57 are dropped; an email"
                                    + " address is at most 64 characters, with one @ and a dot after it, and is kept in lower case.")
            @Size(max = 254)
            String value) {}
}
