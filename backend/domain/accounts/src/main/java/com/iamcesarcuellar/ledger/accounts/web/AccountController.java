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
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.identity.RequiresPermission;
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
    @GetMapping
    @RequiresPermission(Permission.ACCOUNTS_VIEW)
    public ItemsResponse<AccountResponse> chart(ActiveOrganization active) {
        return new ItemsResponse<>(
                accounts.chart(active).stream().map(AccountResponse::of).toList());
    }

    @GetMapping("/{accountId}")
    @RequiresPermission(Permission.ACCOUNTS_VIEW)
    public AccountResponse get(ActiveOrganization active, @PathVariable UUID accountId) {
        return AccountResponse.of(accounts.get(active, accountId));
    }

    /** Accepts an Idempotency-Key: a retry with the same key answers the first response again. */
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

    @PatchMapping("/{accountId}")
    @RequiresPermission(Permission.ACCOUNTS_MANAGE)
    public AccountResponse rename(
            ActiveOrganization active, @PathVariable UUID accountId, @Valid @RequestBody RenameAccountRequest body) {
        return AccountResponse.of(accounts.rename(active, accountId, body.name()));
    }

    @PostMapping("/{accountId}/close")
    @RequiresPermission(Permission.ACCOUNTS_MANAGE)
    public AccountResponse close(ActiveOrganization active, @PathVariable UUID accountId) {
        return AccountResponse.of(accounts.close(active, accountId));
    }

    @PostMapping("/{accountId}/reopen")
    @RequiresPermission(Permission.ACCOUNTS_MANAGE)
    public AccountResponse reopen(ActiveOrganization active, @PathVariable UUID accountId) {
        return AccountResponse.of(accounts.reopen(active, accountId));
    }
}
