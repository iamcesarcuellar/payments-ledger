package com.iamcesarcuellar.ledger.ledger.web;

import com.iamcesarcuellar.ledger.ledger.Side;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/** Request bodies of the ledger endpoints. Amounts are JSON integers of the currency's minor unit. */
public final class LedgerRequests {

    private LedgerRequests() {}

    /**
     * One line: a posting account, a side, an amount from 1 to 999 999 999 999 999 in the minor unit of
     * the currency (centavos for COP), and the currency, which must be the account's.
     */
    public record LineRequest(
            @NotNull
            @Schema(
                    description = "The identifier of the account the line moves: an active posting account of"
                            + " the organization, in the line's currency.")
            UUID accountId,

            @NotNull
            @Schema(
                    description = "The side of the line. `debit`: raises an asset or expense account and"
                            + " lowers the others; `credit`: raises a liability, equity or income account and"
                            + " lowers the others.")
            Side side,

            @NotNull
            @Schema(
                    description =
                            "The line's amount, in the minor unit of its currency: from 1 to" + " 999,999,999,999,999.")
            Long amount,

            @NotBlank
            @Size(min = 3, max = 3)
            @Schema(
                    description = "The currency, by its ISO 4217 code, in upper or lower case; it must be the"
                            + " account's.")
            String currency) {}

    /** A manual entry: 2 to 100 lines whose debits and credits are equal in each currency. */
    public record CreateEntryRequest(
            @NotBlank
            @Size(max = 200)
            @Schema(description = "What the entry records, 1 to 200 characters; surrounding spaces are" + " dropped.")
            String description,

            @NotNull
            @Schema(
                    description = "The entry's lines, from 2 to 100, numbered from 1 in this order. In each"
                            + " currency the debits must equal the credits, and neither side may pass"
                            + " 999,999,999,999,999.")
            List<@NotNull @Valid LineRequest> lines) {}

    /** Optional: without a description, the reversal takes the original's. */
    public record ReverseEntryRequest(
            @Size(max = 200)
            @Schema(
                    description = "What the reversal records, at most 200 characters; surrounding spaces are"
                            + " dropped. Left out or blank, the reversal takes the original entry's"
                            + " description.")
            String description) {}
}
