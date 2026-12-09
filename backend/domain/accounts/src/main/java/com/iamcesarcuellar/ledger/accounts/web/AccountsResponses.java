package com.iamcesarcuellar.ledger.accounts.web;

import com.iamcesarcuellar.ledger.accounts.AccountKind;
import com.iamcesarcuellar.ledger.accounts.AccountOrigin;
import com.iamcesarcuellar.ledger.accounts.AccountPurpose;
import com.iamcesarcuellar.ledger.accounts.AccountStatus;
import com.iamcesarcuellar.ledger.accounts.AccountType;
import com.iamcesarcuellar.ledger.accounts.Balance;
import com.iamcesarcuellar.ledger.accounts.BalanceConstraint;
import com.iamcesarcuellar.ledger.accounts.CurrencyBalance;
import com.iamcesarcuellar.ledger.accounts.DocumentType;
import com.iamcesarcuellar.ledger.accounts.HolderKind;
import com.iamcesarcuellar.ledger.accounts.NormalSide;
import com.iamcesarcuellar.ledger.accounts.internal.AccountView;
import com.iamcesarcuellar.ledger.accounts.internal.AccountWithBalance;
import com.iamcesarcuellar.ledger.accounts.internal.CurrencyRepository.CurrencyView;
import com.iamcesarcuellar.ledger.accounts.internal.HolderView;
import com.iamcesarcuellar.ledger.accounts.internal.WalletService.WalletWithBalance;
import com.iamcesarcuellar.ledger.accounts.internal.WalletView;
import com.iamcesarcuellar.ledger.common.privacy.Masks;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Response bodies of the accounts endpoints. Codes of types, statuses and purposes are lowercase. */
public final class AccountsResponses {

    private AccountsResponses() {}

    public record ItemsResponse<T>(List<T> items) {}

    /** {@code minorUnits}: decimal places of the minor unit; amounts are integers of that unit. */
    public record CurrencyResponse(String code, int minorUnits) {

        static CurrencyResponse of(CurrencyView view) {
            return new CurrencyResponse(view.code(), view.minorUnits());
        }
    }

    /**
     * The balance of a posting account, in integers of its currency's minor unit: the totals of its
     * debit and credit lines, the balance on its normal side (the ledger balance), what holds set aside
     * of it, and what is available: the balance minus what is held. Only accounts that may not go
     * negative take holds; every other account holds zero and has its whole balance available.
     */
    public record BalanceResponse(long debits, long credits, long balance, long held, long available) {

        static BalanceResponse of(Balance balance) {
            return balance == null
                    ? null
                    : new BalanceResponse(
                            balance.debits(),
                            balance.credits(),
                            balance.balance(),
                            balance.held(),
                            balance.available());
        }
    }

    /**
     * What a group's posting accounts and subgroups hold in one currency, on the group's normal side: the
     * balance, what holds set aside of it, and what is available.
     */
    public record TotalResponse(String currency, long balance, long held, long available) {

        static List<TotalResponse> of(List<CurrencyBalance> totals) {
            return totals == null
                    ? null
                    : totals.stream()
                            .map(total -> new TotalResponse(
                                    total.currency(), total.balance(), total.held(), total.available()))
                            .toList();
        }
    }

    /**
     * An account of the chart. {@code balance} is set for posting accounts and {@code totals} for
     * groups, both only for callers who may see entries; a group without money has empty totals.
     */
    public record AccountResponse(
            UUID id,
            String code,
            String name,
            AccountType type,
            NormalSide normalSide,
            AccountKind kind,
            String currency,
            UUID parentId,
            BalanceConstraint balanceConstraint,
            AccountOrigin origin,
            AccountPurpose purpose,
            AccountStatus status,
            Instant createdAt,
            Instant closedAt,
            BalanceResponse balance,
            List<TotalResponse> totals) {

        static AccountResponse of(AccountWithBalance described) {
            return of(described.account(), described.balance(), described.totals());
        }

        static AccountResponse of(AccountView view, Balance balance, List<CurrencyBalance> totals) {
            return new AccountResponse(
                    view.id(),
                    view.code(),
                    view.name(),
                    view.type(),
                    view.normalSide(),
                    view.kind(),
                    view.currency(),
                    view.parentId(),
                    view.balanceConstraint(),
                    view.origin(),
                    view.purpose(),
                    view.status(),
                    view.createdAt(),
                    view.closedAt(),
                    BalanceResponse.of(balance),
                    TotalResponse.of(totals));
        }
    }

    /**
     * A holder's identity document. Its number is masked, whoever asks: four asterisks and its last characters (ADR 180);
     * the withholding summary is where it is whole, for whoever holds {@code personal.data.view}.
     */
    public record DocumentResponse(DocumentType type, String number) {}

    /** A wallet's holder; {@code document} is absent until one is given. */
    public record HolderResponse(
            UUID id, HolderKind kind, String name, String externalReference, DocumentResponse document) {

        static HolderResponse of(HolderView view) {
            return new HolderResponse(
                    view.id(),
                    view.kind(),
                    view.name(),
                    view.externalReference(),
                    view.document() == null
                            ? null
                            : new DocumentResponse(
                                    view.document().type(),
                                    Masks.masked(view.document().number())));
        }
    }

    /**
     * A wallet with its holder and its ledger account; the wallet's status is the account's, and its
     * balance, held and available amounts are the account's.
     */
    public record WalletResponse(
            UUID id,
            String currency,
            AccountStatus status,
            HolderResponse holder,
            AccountResponse account,
            Instant createdAt,
            Instant closedAt) {

        static WalletResponse of(WalletWithBalance described) {
            WalletView view = described.wallet();
            return new WalletResponse(
                    view.id(),
                    view.currency(),
                    view.status(),
                    HolderResponse.of(view.holder()),
                    AccountResponse.of(view.account(), described.balance(), null),
                    view.createdAt(),
                    view.closedAt());
        }
    }

    /** {@code nextCursor} is absent on the last page; pass it as {@code cursor} to get the next one. */
    public record WalletPageResponse(List<WalletResponse> items, String nextCursor) {}
}
