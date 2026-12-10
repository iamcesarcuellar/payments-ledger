package com.iamcesarcuellar.ledger.accounts.web;

import com.iamcesarcuellar.ledger.accounts.internal.AccountService;
import com.iamcesarcuellar.ledger.accounts.internal.AccountService.CustomAccount;
import com.iamcesarcuellar.ledger.accounts.internal.AccountWithBalance;
import com.iamcesarcuellar.ledger.accounts.web.AccountsRequests.CreateAccountRequest;
import com.iamcesarcuellar.ledger.accounts.web.AccountsRequests.RenameAccountRequest;
import com.iamcesarcuellar.ledger.accounts.web.AccountsResponses.AccountResponse;
import com.iamcesarcuellar.ledger.accounts.web.AccountsResponses.ItemsResponse;
import com.iamcesarcuellar.ledger.common.idempotency.Idempotency;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyKey;
import com.iamcesarcuellar.ledger.common.idempotency.IdempotencyScope;
import com.iamcesarcuellar.ledger.common.problem.ApiProblems;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The chart of accounts of the active organization, with balances. Wallet accounts are listed under
 * /wallets.
 */
@RestController
@RequestMapping("/api/v1/accounts")
public class AccountController {

    private final AccountService accounts;
    private final Idempotency idempotency;

    public AccountController(AccountService accounts, Idempotency idempotency) {
        this.accounts = accounts;
        this.idempotency = idempotency;
    }

    /**
     * Every account of the chart except wallet accounts, ordered by code; parentId builds the tree.
     * Posting accounts carry their balance and groups their totals per currency, wallets included.
     */
    @Operation(
            summary = "Lists the organization's chart of accounts, without wallet accounts",
            description = "Lists every account of the chart except wallets' accounts, ordered by code; each"
                    + " account's `parentId` names the group it sits under. A posting account carries its balance,"
                    + " and a group its totals per currency, which include wallets' accounts.")
    @ApiProblems({})
    @GetMapping
    @RequiresPermission(Permission.ACCOUNTS_VIEW)
    public ItemsResponse<AccountResponse> chart(ActiveOrganization active) {
        return new ItemsResponse<>(
                accounts.chart(active).stream().map(AccountResponse::of).toList());
    }

    @Operation(
            summary = "Reads an account, with its balance or its totals",
            description = "Reads one account of the organization, wallets' accounts included. A posting account"
                    + " carries its balance, and a group its totals per currency.")
    @ApiProblems({"account-not-found"})
    @GetMapping("/{accountId}")
    @RequiresPermission(Permission.ACCOUNTS_VIEW)
    public AccountResponse get(
            ActiveOrganization active,
            @Parameter(description = "The account's identifier.") @PathVariable UUID accountId) {
        return AccountResponse.of(accounts.get(active, accountId));
    }

    /** Accepts an Idempotency-Key: a retry with the same key answers the first response again. */
    @Operation(
            summary = "Creates an account of the organization's own under a group of the chart",
            description = "Creates a group, or a posting account in one currency, under an active group of the"
                    + " chart other than the customer and merchant wallet groups. The account takes the group's"
                    + " type, starts active and has the origin `custom`. Answers 201 with the created account.")
    @ApiProblems({
        "parent-account-closed",
        "account-code-taken",
        "parent-account-not-found",
        "parent-not-a-group",
        "parent-reserved-for-wallets",
        "currency-not-supported"
    })
    @ApiResponse(
            responseCode = "201",
            description = "Created",
            useReturnTypeSchema = true,
            headers = @Header(name = "Location", description = "The path the created resource is read at."))
    @PostMapping
    @RequiresPermission(Permission.ACCOUNTS_MANAGE)
    public ResponseEntity<AccountResponse> create(
            ActiveOrganization active, IdempotencyKey idempotencyKey, @Valid @RequestBody CreateAccountRequest body) {
        return idempotency.execute(
                idempotencyKey, IdempotencyScope.organization(active.organizationId()), active.actorId(), () -> {
                    AccountWithBalance account = accounts.create(
                            active,
                            new CustomAccount(
                                    body.parentId(),
                                    body.code(),
                                    body.name(),
                                    body.kind(),
                                    body.currency(),
                                    body.balanceConstraint()));
                    return ResponseEntity.created(URI.create(
                                    "/api/v1/accounts/" + account.account().id()))
                            .body(AccountResponse.of(account));
                });
    }

    @Operation(
            summary = "Renames an account",
            description = "Renames an account the organization created, active or closed; system accounts and"
                    + " wallets' accounts cannot be renamed. Nothing but the name changes.")
    @ApiProblems({"account-not-found", "system-account-locked", "wallet-account-locked"})
    @PatchMapping("/{accountId}")
    @RequiresPermission(Permission.ACCOUNTS_MANAGE)
    public AccountResponse rename(
            ActiveOrganization active,
            @Parameter(description = "The account's identifier.") @PathVariable UUID accountId,
            @Valid @RequestBody RenameAccountRequest body) {
        return AccountResponse.of(accounts.rename(active, accountId, body.name()));
    }

    @Operation(
            summary = "Closes an account",
            description = "Closes an account the organization created, so that it takes no new entries; the account"
                    + " is kept and can be reopened. A group closes only when every account inside it is closed, and"
                    + " a posting account only at a zero balance. Closing a closed account changes nothing.")
    @ApiProblems({
        "account-not-found",
        "system-account-locked",
        "wallet-account-locked",
        "account-has-active-children",
        "account-has-balance"
    })
    @PostMapping("/{accountId}/close")
    @RequiresPermission(Permission.ACCOUNTS_MANAGE)
    public AccountResponse close(
            ActiveOrganization active,
            @Parameter(description = "The account's identifier.") @PathVariable UUID accountId) {
        return AccountResponse.of(accounts.close(active, accountId));
    }

    @Operation(
            summary = "Reopens a closed account",
            description = "Reopens a closed account the organization created, so that it takes entries again. The"
                    + " group it sits under must be active. Reopening an active account changes nothing.")
    @ApiProblems({"account-not-found", "system-account-locked", "wallet-account-locked", "parent-account-closed"})
    @PostMapping("/{accountId}/reopen")
    @RequiresPermission(Permission.ACCOUNTS_MANAGE)
    public AccountResponse reopen(
            ActiveOrganization active,
            @Parameter(description = "The account's identifier.") @PathVariable UUID accountId) {
        return AccountResponse.of(accounts.reopen(active, accountId));
    }
}
