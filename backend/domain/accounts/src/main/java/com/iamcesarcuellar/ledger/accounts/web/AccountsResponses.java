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
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Response bodies of the accounts endpoints. Codes of types, statuses and purposes are lowercase. */
public final class AccountsResponses {

    private AccountsResponses() {}

    public record ItemsResponse<T>(
            @Schema(description = "The items, ordered by code.")
            List<T> items) {}

    /** {@code minorUnits}: decimal places of the minor unit; amounts are integers of that unit. */
    public record CurrencyResponse(
            @Schema(description = "The currency, by its ISO 4217 code.")
            String code,

            @Schema(
                    description = "The decimal places of the currency's minor unit, from 0 to 4: with 2, an"
                            + " amount of 12345 is 123.45.")
            int minorUnits) {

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
    public record BalanceResponse(
            @Schema(description = "The total of the account's debit lines, in the minor unit of its currency.")
            long debits,

            @Schema(description = "The total of the account's credit lines, in the minor unit of its currency.")
            long credits,

            @Schema(
                    description = "The ledger balance on the account's normal side, in the minor unit of its"
                            + " currency: debits minus credits on a debit-normal account, credits minus"
                            + " debits on a credit-normal one.")
            long balance,

            @Schema(
                    description = "What holds set aside of the balance, in the minor unit of its currency;"
                            + " always zero on an account without the `non_negative` constraint.")
            long held,

            @Schema(description = "The balance minus what is held, in the minor unit of its currency.")
            long available) {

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
    public record TotalResponse(
            @Schema(description = "The currency, by its ISO 4217 code.")
            String currency,

            @Schema(
                    description = "The sum of the balances of the posting accounts beneath the group in this"
                            + " currency, in the minor unit of its currency.")
            long balance,

            @Schema(description = "What holds set aside of those balances, in the minor unit of its currency.")
            long held,

            @Schema(description = "The balance minus what is held, in the minor unit of its currency.")
            long available) {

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
     * groups, both only for callers who may see entries; a group with no posting account beneath it has
     * empty totals.
     */
    public record AccountResponse(
            @Schema(description = "The account's identifier.")
            UUID id,

            @Schema(
                    description = "The account's code, unique in the organization: four digits for a system"
                            + " account; for any other, its parent's code, a dot and a segment, such as"
                            + " `2100.0000001` for a wallet's account.")
            String code,

            @Schema(description = "The account's name; a wallet's account has its holder's name.")
            String name,

            @Schema(
                    description = "The account's class in the chart, the same as its parent's. `asset`: what"
                            + " the organization owns or is owed; `liability`: what it owes; `equity`: the"
                            + " owners' stake; `income`: what it earns; `expense`: what it spends.")
            AccountType type,

            @Schema(
                    description = "The side on which the balance grows, set by the type. `debit`: debits"
                            + " raise the balance, for assets and expenses; `credit`: credits raise it, for"
                            + " the other types.")
            NormalSide normalSide,

            @Schema(
                    description = "Whether the account gathers other accounts or receives entries. `group`:"
                            + " gathers other accounts and receives no entries; `posting`: receives entries,"
                            + " in one currency.")
            AccountKind kind,

            @Schema(description = "The currency, by its ISO 4217 code; null for a group.")
            String currency,

            @Schema(
                    description = "The identifier of the group the account sits under; null for the top"
                            + " group of each type.")
            UUID parentId,

            @Schema(
                    description = "What the ledger enforces on the balance. `none`: the balance may go below"
                            + " zero; `non_negative`: the balance, less what holds set aside, may not go below"
                            + " zero. Groups and system accounts have `none`, and wallets' accounts"
                            + " `non_negative`.")
            BalanceConstraint balanceConstraint,

            @Schema(
                    description = "Who manages the account. `system`: part of the chart every organization"
                            + " starts with, never renamed, closed or reopened through the API; `custom`:"
                            + " created by the organization; `wallet`: a wallet's account, opened with the"
                            + " wallet and closed or reopened only through it.")
            AccountOrigin origin,

            @Schema(
                    description = "The role of a system account; null for any other account. `assets`: the"
                            + " assets group; `rail_clearing`: money in transit through the simulated"
                            + " instant-payment rail until it settles; `payout_bank`: the account at the"
                            + " simulated bank that payouts are paid from, one per currency; `liabilities`:"
                            + " the liabilities group; `customer_wallets`: the group of customers' wallet"
                            + " accounts; `merchant_wallets`: the group of merchants' wallet accounts;"
                            + " `payouts_in_transit`: payouts that left their wallet and that the bank has"
                            + " not paid or rejected yet; `vat_payable`: the VAT charged on fees, still owed;"
                            + " `withholdings_payable`: the taxes withheld, still owed;"
                            + " `incoming_payments_to_return`: incoming payments the rail settled for a"
                            + " wallet that no longer took them, owed back to the payer;"
                            + " `payouts_to_return`: payouts that came back when their wallet no longer took"
                            + " entries, owed to its holder; `unidentified_rail_funds`: money the rail's"
                            + " settlement file shows and the ledger has not identified, owed until it is;"
                            + " `equity`: the equity group; `capital`: the capital the owners contributed;"
                            + " `income`: the income group; `fee_income`: the fees merchants are charged on"
                            + " incoming payments; `expenses`: the expenses group; `rail_costs`: what the"
                            + " rail charges, which no operation posts to; `bank_costs`: what the bank"
                            + " charges for batches, which no operation posts to;"
                            + " `reconciliation_adjustments`: the adjusting entries that settle"
                            + " reconciliation differences.")
            AccountPurpose purpose,

            @Schema(
                    description = "Whether the account takes entries. `active`: it takes new entries;"
                            + " `closed`: it takes no new entries until it is reopened. Accounts are never"
                            + " deleted.")
            AccountStatus status,

            @Schema(description = "When the account was created.")
            Instant createdAt,

            @Schema(description = "When the account was closed; null while it is active.")
            Instant closedAt,

            @Schema(
                    description = "The posting account's balance; null for a group, and when the caller lacks"
                            + " the `entries.view` permission.")
            BalanceResponse balance,

            @Schema(
                    description = "The totals of the posting accounts beneath the group, wallets' accounts"
                            + " included, one per currency, ordered by currency; empty when no posting"
                            + " account is beneath. Null for a posting account, and when the caller lacks"
                            + " the `entries.view` permission.")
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
    public record DocumentResponse(
            @Schema(
                    description = "The kind of document. `cc`: citizenship card; `ce`: foreigner's identity"
                            + " card; `nit`: tax identification number, with its check digit; `pp`:"
                            + " passport.")
            DocumentType type,

            @Schema(
                    description = "The document's number, masked: four asterisks and its last characters (at"
                            + " most four, and never more than half).")
            String number) {}

    /** A wallet's holder; {@code document} is null until one is given. */
    public record HolderResponse(
            @Schema(description = "The holder's identifier.")
            UUID id,

            @Schema(
                    description = "The holder's kind. `customer`: its wallets go under the customer wallets"
                            + " group; `merchant`: its wallets go under the merchant wallets group, and its"
                            + " incoming payments go through the organization's pricing.")
            HolderKind kind,

            @Schema(description = "The holder's name.") String name,

            @Schema(description = "The organization's own reference for the holder.")
            String externalReference,

            @Schema(description = "The holder's identity document; null until one is given.")
            DocumentResponse document) {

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
            @Schema(description = "The wallet's identifier.")
            UUID id,

            @Schema(description = "The currency, by its ISO 4217 code.")
            String currency,

            @Schema(
                    description = "The status of the wallet's account. `active`: it takes new entries;"
                            + " `closed`: it takes no new entries until it is reopened.")
            AccountStatus status,

            @Schema(description = "The wallet's holder.") HolderResponse holder,

            @Schema(description = "The wallet's ledger account, with its balance; its `totals` is null.")
            AccountResponse account,

            @Schema(description = "When the wallet was created.")
            Instant createdAt,

            @Schema(description = "When the wallet's account was closed; null while it is active.")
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

    /** {@code nextCursor} is null on the last page; pass it as {@code cursor} to get the next one. */
    public record WalletPageResponse(
            @Schema(description = "The page's wallets, newest first.")
            List<WalletResponse> items,

            @Schema(description = "The cursor of the next page, passed back as `cursor`; null on the last page.")
            String nextCursor) {}
}
