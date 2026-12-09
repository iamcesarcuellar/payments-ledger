package com.iamcesarcuellar.ledger.payouts.web;

import com.iamcesarcuellar.ledger.payouts.BankAccountType;
import io.swagger.v3.oas.annotations.media.Schema;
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
            @Schema(
                    description = "The code of the destination's bank: four digits, as "
                            + "`GET /api/v1/payouts/banks` lists them. A code the list does not have is "
                            + "kept without a name, and the simulated bank rejects payouts to it with "
                            + "`RC01`.")
            @NotNull
            @Pattern(regexp = "[0-9]{4}")
            String bankCode,

            @Schema(
                    description = "The kind of bank account. `savings`: a savings account; `checking`: a "
                            + "checking account.")
            @NotNull
            BankAccountType accountType,

            @Schema(description = "The account's number: 6 to 20 digits. Answers show it masked.")
            @NotNull
            @Pattern(regexp = "[0-9]{6,20}")
            String accountNumber) {}

    /** A payout from a wallet to one of its destinations. */
    public record PayoutRequest(
            @Schema(
                    description = "The identifier of the wallet the payout takes its amount from: an active "
                            + "wallet in COP.")
            @NotNull
            UUID walletId,

            @Schema(
                    description = "The identifier of the destination to pay to: an active destination of the "
                            + "same wallet.")
            @NotNull
            UUID destinationId,

            @Schema(
                    description = "The amount to pay out, in the minor unit of its currency: from 100,000 to "
                            + "5,000,000,000 (COP 1,000 to COP 50,000,000) unless configured otherwise.")
            @NotNull
            Long amount) {}
}
