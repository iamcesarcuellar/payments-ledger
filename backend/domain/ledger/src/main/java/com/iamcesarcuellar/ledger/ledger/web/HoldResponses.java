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
            UUID id, String code, String name, AccountOrigin origin, AccountPurpose purpose, UUID walletId) {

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
            UUID id,
            HoldStatus status,
            HoldAccountResponse account,
            String currency,
            long amount,
            long capturedAmount,
            long releasedAmount,
            String description,
            Instant createdAt,
            UUID createdBy,
            ActorKind createdByKind,
            Instant expiresAt,
            Instant resolvedAt,
            UUID resolvedBy,
            ActorKind resolvedByKind,
            UUID captureEntryId,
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

    /** {@code nextCursor} is absent on the last page; pass it as {@code cursor} to get the next one. */
    public record HoldPageResponse(List<HoldResponse> items, String nextCursor) {}
}
