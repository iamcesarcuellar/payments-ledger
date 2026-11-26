package com.iamcesarcuellar.ledger.accounts.web;

import com.iamcesarcuellar.ledger.accounts.AccountKind;
import com.iamcesarcuellar.ledger.accounts.AccountOrigin;
import com.iamcesarcuellar.ledger.accounts.AccountPurpose;
import com.iamcesarcuellar.ledger.accounts.AccountStatus;
import com.iamcesarcuellar.ledger.accounts.AccountType;
import com.iamcesarcuellar.ledger.accounts.BalanceConstraint;
import com.iamcesarcuellar.ledger.accounts.HolderKind;
import com.iamcesarcuellar.ledger.accounts.NormalSide;
import com.iamcesarcuellar.ledger.accounts.internal.AccountView;
import com.iamcesarcuellar.ledger.accounts.internal.CurrencyRepository.CurrencyView;
import com.iamcesarcuellar.ledger.accounts.internal.HolderView;
import com.iamcesarcuellar.ledger.accounts.internal.WalletView;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Response bodies of the accounts endpoints. Codes of types, statuses and purposes are lowercase. */
public final class AccountsResponses {

    private AccountsResponses() {
    }

    public record ItemsResponse<T>(List<T> items) {
    }

    /** {@code minorUnits}: decimal places of the minor unit; amounts are integers of that unit. */
    public record CurrencyResponse(String code, int minorUnits) {

        static CurrencyResponse of(CurrencyView view) {
            return new CurrencyResponse(view.code(), view.minorUnits());
        }
    }

    public record AccountResponse(UUID id, String code, String name, AccountType type, NormalSide normalSide,
            AccountKind kind, String currency, UUID parentId, BalanceConstraint balanceConstraint, AccountOrigin origin,
            AccountPurpose purpose, AccountStatus status, Instant createdAt, Instant closedAt) {

        static AccountResponse of(AccountView view) {
            return new AccountResponse(view.id(), view.code(), view.name(), view.type(), view.normalSide(), view.kind(),
                    view.currency(), view.parentId(), view.balanceConstraint(), view.origin(), view.purpose(),
                    view.status(), view.createdAt(), view.closedAt());
        }
    }

    public record HolderResponse(UUID id, HolderKind kind, String name, String externalReference) {

        static HolderResponse of(HolderView view) {
            return new HolderResponse(view.id(), view.kind(), view.name(), view.externalReference());
        }
    }

    /** A wallet with its holder and its ledger account; the wallet's status is the account's. */
    public record WalletResponse(UUID id, String currency, AccountStatus status, HolderResponse holder,
            AccountResponse account, Instant createdAt, Instant closedAt) {

        static WalletResponse of(WalletView view) {
            return new WalletResponse(view.id(), view.currency(), view.status(), HolderResponse.of(view.holder()),
                    AccountResponse.of(view.account()), view.createdAt(), view.closedAt());
        }
    }

    /** {@code nextCursor} is absent on the last page; pass it as {@code cursor} to get the next one. */
    public record WalletPageResponse(List<WalletResponse> items, String nextCursor) {
    }
}
