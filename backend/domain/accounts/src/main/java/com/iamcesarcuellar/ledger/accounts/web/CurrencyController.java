package com.iamcesarcuellar.ledger.accounts.web;

import com.iamcesarcuellar.ledger.accounts.internal.AccountService;
import com.iamcesarcuellar.ledger.accounts.web.AccountsResponses.CurrencyResponse;
import com.iamcesarcuellar.ledger.accounts.web.AccountsResponses.ItemsResponse;
import com.iamcesarcuellar.ledger.common.problem.ApiProblems;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** The currencies accounts and wallets can hold. Every entry balances in each currency on its own. */
@RestController
public class CurrencyController {

    private final AccountService accounts;

    public CurrencyController(AccountService accounts) {
        this.accounts = accounts;
    }

    @Operation(
            summary = "Lists the currencies accounts and wallets can hold",
            description = "Lists the currencies a posting account or a wallet can be opened in, ordered by code, each"
                    + " with the decimal places of its minor unit. The list is the same for every organization.")
    @ApiProblems({})
    @GetMapping("/api/v1/currencies")
    @RequiresPermission(Permission.ACCOUNTS_VIEW)
    public ItemsResponse<CurrencyResponse> list(ActiveOrganization active) {
        return new ItemsResponse<>(
                accounts.currencies(active).stream().map(CurrencyResponse::of).toList());
    }
}
