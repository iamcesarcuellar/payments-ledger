package com.iamcesarcuellar.ledger.accounts.web;

import com.iamcesarcuellar.ledger.accounts.internal.AccountService;
import com.iamcesarcuellar.ledger.accounts.internal.AccountService.CustomAccount;
import com.iamcesarcuellar.ledger.accounts.internal.AccountView;
import com.iamcesarcuellar.ledger.accounts.web.AccountsRequests.CreateAccountRequest;
import com.iamcesarcuellar.ledger.accounts.web.AccountsRequests.RenameAccountRequest;
import com.iamcesarcuellar.ledger.accounts.web.AccountsResponses.AccountResponse;
import com.iamcesarcuellar.ledger.accounts.web.AccountsResponses.ItemsResponse;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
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

/** The chart of accounts of the active organization. Wallet accounts are listed under /wallets. */
@RestController
@RequestMapping("/api/v1/accounts")
public class AccountController {

    private final AccountService accounts;

    public AccountController(AccountService accounts) {
        this.accounts = accounts;
    }

    /** Every account of the chart except wallet accounts, ordered by code; parentId builds the tree. */
    @GetMapping
    public ItemsResponse<AccountResponse> chart(ActiveOrganization active) {
        return new ItemsResponse<>(accounts.chart(active).stream().map(AccountResponse::of).toList());
    }

    @GetMapping("/{accountId}")
    public AccountResponse get(ActiveOrganization active, @PathVariable UUID accountId) {
        return AccountResponse.of(accounts.get(active, accountId));
    }

    @PostMapping
    public ResponseEntity<AccountResponse> create(ActiveOrganization active, @Valid @RequestBody CreateAccountRequest body) {
        AccountView account = accounts.create(active, new CustomAccount(body.parentId(), body.code(), body.name(),
                body.kind(), body.currency(), body.balanceConstraint()));
        return ResponseEntity.created(URI.create("/api/v1/accounts/" + account.id())).body(AccountResponse.of(account));
    }

    @PatchMapping("/{accountId}")
    public AccountResponse rename(ActiveOrganization active, @PathVariable UUID accountId,
            @Valid @RequestBody RenameAccountRequest body) {
        return AccountResponse.of(accounts.rename(active, accountId, body.name()));
    }

    @PostMapping("/{accountId}/close")
    public AccountResponse close(ActiveOrganization active, @PathVariable UUID accountId) {
        return AccountResponse.of(accounts.close(active, accountId));
    }

    @PostMapping("/{accountId}/reopen")
    public AccountResponse reopen(ActiveOrganization active, @PathVariable UUID accountId) {
        return AccountResponse.of(accounts.reopen(active, accountId));
    }
}
