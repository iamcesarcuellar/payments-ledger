package com.iamcesarcuellar.ledger.payments.web;

import com.iamcesarcuellar.ledger.payments.KeyType;
import com.iamcesarcuellar.ledger.payments.RefundReason;
import com.iamcesarcuellar.ledger.payments.ReturnReason;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** Request bodies of the payments endpoints. */
public final class PaymentsRequests {

    private PaymentsRequests() {}

    /** The return of a payment, whole, and why. */
    public record ReturnPaymentRequest(@NotNull ReturnReason reason) {}

    /** A refund of part or all of a payment: an amount in minor units of COP, and why. */
    public record RefundRequest(
            @NotNull @Positive Long amount, @NotNull RefundReason reason) {}

    /**
     * A payment key for the wallet. {@code value} is given for mobile (a Colombian mobile number) and email keys
     * only: the ledger writes the others itself (the holder's document number, an alphanumeric identifier, a
     * merchant code).
     */
    public record RegisterKeyRequest(
            @NotNull KeyType type, @Size(max = 254) String value) {}
}
