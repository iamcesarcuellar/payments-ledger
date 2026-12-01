package com.iamcesarcuellar.ledger.payouts.web;

import com.iamcesarcuellar.ledger.payouts.BankAccountType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;

/** Request bodies of the payouts endpoints. Amounts are integers of the minor unit of COP. */
public final class PayoutsRequests {

    private PayoutsRequests() {}

    /**
     * A bank account to pay a wallet out to: the bank's four-digit code (one of the bank's directory, from
     * {@code GET /api/v1/payouts/banks}), the kind of account and its number, 6 to 20 digits. The holder's name and
     * document are the wallet's.
     */
    public record DestinationRequest(
            @NotNull @Pattern(regexp = "[0-9]{4}") String bankCode,
            @NotNull BankAccountType accountType,
            @NotNull @Pattern(regexp = "[0-9]{6,20}") String accountNumber) {}

    /** A payout from a wallet to one of its destinations. */
    public record PayoutRequest(
            @NotNull UUID walletId,
            @NotNull UUID destinationId,
            @NotNull Long amount) {}
}
