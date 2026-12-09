package com.iamcesarcuellar.ledger.ledger.web;

import com.iamcesarcuellar.ledger.accounts.AccountOrigin;
import com.iamcesarcuellar.ledger.accounts.AccountPurpose;
import com.iamcesarcuellar.ledger.accounts.AccountSummary;
import com.iamcesarcuellar.ledger.common.ids.ActorKind;
import com.iamcesarcuellar.ledger.common.ids.Actors;
import com.iamcesarcuellar.ledger.ledger.Hold;
import com.iamcesarcuellar.ledger.ledger.HoldStatus;
import com.iamcesarcuellar.ledger.ledger.internal.HoldService.HoldDetail;
import com.iamcesarcuellar.ledger.ledger.web.LedgerResponses.OriginResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Response bodies of the hold endpoints. Amounts are integers of each currency's minor unit. */
public final class HoldResponses {

    private HoldResponses() {}

    /**
     * The held account, named as the chart names it; system accounts also carry their purpose, and a
     * wallet's account the wallet's identifier.
     */
    public record HoldAccountResponse(
            @Schema(description = "The account's identifier.")
            UUID id,

            @Schema(description = "The account's code in the chart of accounts.")
            String code,

            @Schema(description = "The account's name in the chart of accounts.")
            String name,

            @Schema(
                    description = "Who manages the account. `system`: the system's catalogue of accounts; "
                            + "`custom`: the organization, which created it; `wallet`: a wallet, which opened "
                            + "it.")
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

            @Schema(description = "The wallet's identifier when the account is a wallet's; null otherwise.")
            UUID walletId) {

        static HoldAccountResponse of(UUID accountId, AccountSummary account) {
            return account == null
                    ? new HoldAccountResponse(accountId, null, null, null, null, null)
                    : new HoldAccountResponse(
                            account.id(),
                            account.code(),
                            account.name(),
                            account.origin(),
                            account.purpose(),
                            account.walletId());
        }
    }

    /**
     * A hold. {@code amount} is what it set aside; {@code capturedAmount} what its capture moved out of the
     * account, in the entry {@code captureEntryId}; {@code releasedAmount} what became available again (the
     * rest of a capture, or all of it once released or expired). Both are zero while the hold is active.
     * {@code resolvedAt} and {@code resolvedBy} say when and by whom it was resolved; an expiry has no one.
     */
    public record HoldResponse(
            @Schema(description = "The hold's identifier.") UUID id,

            @Schema(
                    description = "Where the hold stands. `active`: it still sets its amount aside; "
                            + "`captured`: an entry took part or all of it, and the rest is available again; "
                            + "`released`: its whole amount is available again; `expired`: its expiry came "
                            + "first, and its whole amount is available again.")
            HoldStatus status,

            @Schema(description = "The account the hold is on, as it is now.")
            HoldAccountResponse account,

            @Schema(description = "The currency, by its ISO 4217 code.")
            String currency,

            @Schema(description = "What the hold sets aside, in the minor unit of its currency.")
            long amount,

            @Schema(
                    description = "What the capture took out of the account, in the minor unit of its "
                            + "currency; 0 unless the hold is captured.")
            long capturedAmount,

            @Schema(
                    description = "What became available again, in the minor unit of its currency: 0 while the "
                            + "hold is active, the amount minus the captured amount after a capture, and the "
                            + "whole amount once released or expired.")
            long releasedAmount,

            @Schema(description = "What the hold is for.") String description,

            @Schema(description = "When the hold was created.")
            Instant createdAt,

            @Schema(
                    description = "Who placed the hold: a member's identifier, an API token's, or the nil UUID "
                            + "for the system.")
            UUID createdBy,

            @Schema(
                    description = "The kind of actor that placed the hold. `person`: a member signed in to the "
                            + "panel; `token`: an API token of the organization; `system`: the system itself, "
                            + "such as a scheduled job or an answer of the simulated instant-payment rail.")
            ActorKind createdByKind,

            @Schema(
                    description = "When the hold expires, from 1 minute to 30 days after it was placed; from "
                            + "then on it can no longer be captured.")
            Instant expiresAt,

            @Schema(description = "When the hold was captured, released or expired; null while it is active.")
            Instant resolvedAt,

            @Schema(
                    description = "Who captured or released the hold, in the form of `createdBy`; null while "
                            + "the hold is active, and for a hold that expired.")
            UUID resolvedBy,

            @Schema(
                    description = "The kind of actor that captured or released the hold, with the values of "
                            + "`createdByKind`; null when `resolvedBy` is.")
            ActorKind resolvedByKind,

            @Schema(
                    description = "The identifier of the capture's entry, of kind `hold_capture`; null unless "
                            + "the hold is captured.")
            UUID captureEntryId,

            @Schema(
                    description = "The operation that placed the hold: type `incoming_payment` for a payment's "
                            + "release schedule, `payment_return` for a return, or `payment_refund` for a "
                            + "refund. Null for a hold placed through the holds endpoints.")
            OriginResponse origin) {

        static HoldResponse of(HoldDetail detail) {
            Hold hold = detail.hold();
            return new HoldResponse(
                    hold.id(),
                    hold.status(),
                    HoldAccountResponse.of(hold.accountId(), detail.account()),
                    hold.currency(),
                    hold.amount(),
                    hold.capturedAmount(),
                    hold.releasedAmount(),
                    hold.description(),
                    hold.createdAt(),
                    hold.createdBy(),
                    Actors.kindOf(hold.createdBy()),
                    hold.expiresAt(),
                    hold.resolvedAt(),
                    hold.resolvedBy(),
                    Actors.kindOf(hold.resolvedBy()),
                    hold.captureEntryId(),
                    hold.origin() == null
                            ? null
                            : new OriginResponse(
                                    hold.origin().type(), hold.origin().id()));
        }
    }

    /** {@code nextCursor} is null on the last page; pass it as {@code cursor} to get the next one. */
    public record HoldPageResponse(
            @Schema(description = "The page's holds, newest first.")
            List<HoldResponse> items,

            @Schema(description = "The cursor of the next page, passed back as `cursor`; null on the last page.")
            String nextCursor) {}
}
