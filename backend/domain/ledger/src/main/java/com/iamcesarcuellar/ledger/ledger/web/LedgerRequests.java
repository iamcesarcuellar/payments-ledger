package com.iamcesarcuellar.ledger.ledger.web;

import com.iamcesarcuellar.ledger.ledger.Side;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/** Request bodies of the ledger endpoints. Amounts are JSON integers of the currency's minor unit. */
public final class LedgerRequests {

    private LedgerRequests() {
    }

    /**
     * One line: a posting account, a side, an amount from 1 to 999 999 999 999 999 in the minor unit of
     * the currency (centavos for COP), and the currency, which must be the account's.
     */
    public record LineRequest(
            @NotNull UUID accountId,
            @NotNull Side side,
            @NotNull Long amount,
            @NotBlank @Size(min = 3, max = 3) String currency) {
    }

    /** A manual entry: 2 to 100 lines whose debits and credits are equal in each currency. */
    public record CreateEntryRequest(
            @NotBlank @Size(max = 200) String description,
            @NotNull List<@NotNull @Valid LineRequest> lines) {
    }

    /** Optional: without a description, the reversal takes the original's. */
    public record ReverseEntryRequest(@Size(max = 200) String description) {
    }
}
