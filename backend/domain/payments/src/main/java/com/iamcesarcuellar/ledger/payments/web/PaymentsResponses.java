package com.iamcesarcuellar.ledger.payments.web;

import com.iamcesarcuellar.ledger.accounts.WalletSummary;
import com.iamcesarcuellar.ledger.common.ids.ActorKind;
import com.iamcesarcuellar.ledger.common.ids.Actors;
import com.iamcesarcuellar.ledger.common.privacy.Masks;
import com.iamcesarcuellar.ledger.payments.KeyStatus;
import com.iamcesarcuellar.ledger.payments.KeyType;
import com.iamcesarcuellar.ledger.payments.PaymentStatus;
import com.iamcesarcuellar.ledger.payments.RefundReason;
import com.iamcesarcuellar.ledger.payments.RefundStatus;
import com.iamcesarcuellar.ledger.payments.ReturnReason;
import com.iamcesarcuellar.ledger.payments.ReturnStatus;
import com.iamcesarcuellar.ledger.payments.StatusReason;
import com.iamcesarcuellar.ledger.payments.internal.IncomingPayment;
import com.iamcesarcuellar.ledger.payments.internal.PaymentQueryService.PaymentDetail;
import com.iamcesarcuellar.ledger.payments.internal.PaymentRefund;
import com.iamcesarcuellar.ledger.payments.internal.PaymentReturn;
import com.iamcesarcuellar.ledger.payments.internal.QrService.QrCode;
import com.iamcesarcuellar.ledger.payments.internal.WalletKey;
import com.iamcesarcuellar.ledger.pricing.Charge;
import com.iamcesarcuellar.ledger.pricing.ChargeConcept;
import com.iamcesarcuellar.ledger.pricing.ChargeSet;
import com.iamcesarcuellar.ledger.pricing.WithholdingTax;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Response bodies of the payments endpoints. Amounts are integers of each currency's minor unit (centavos for COP). */
public final class PaymentsResponses {

    private PaymentsResponses() {}

    /**
     * Who paid, as the rail delivered it: the payer's name and account, and the participant that sent the money. The
     * account is masked, whoever asks (ADR 180).
     */
    public record PayerResponse(
            @Schema(
                    description = "The payer's name, as the simulated rail delivered it; empty when the transfer"
                            + " carried none.")
            String name,

            @Schema(
                    description = "The payer's account, masked: four asterisks and its last characters (at most four,"
                            + " and never more than half); null when the transfer carried none.")
            String account,

            @Schema(
                    description = "The payer's participant at the simulated rail, as the transfer named it; empty"
                            + " when it named none.")
            String participant) {}

    /** The key the payer paid to, as the rail delivered it; a document's value is masked, whoever asks (ADR 180). */
    public record PaymentKeyResponse(
            @Schema(
                    description = "The kind of key the payer paid to, as the transfer named it, such as `mobile`;"
                            + " empty when it named none.")
            String type,

            @Schema(
                    description = "The key's value, as the transfer named it; a `document` key's value is masked:"
                            + " four asterisks and its last characters. Empty when it named none.")
            String value) {

        static PaymentKeyResponse of(String type, String value) {
            return new PaymentKeyResponse(type, KeyType.DOCUMENT.code().equals(type) ? Masks.masked(value) : value);
        }
    }

    /** The wallet a payment named; {@code holderName} is its holder's. */
    public record PaymentWalletResponse(
            @Schema(description = "The wallet's identifier.")
            UUID id,

            @Schema(description = "The name of the wallet's holder.")
            String holderName,

            @Schema(description = "The identifier of the wallet's account in the ledger.")
            UUID accountId,

            @Schema(description = "The code of the wallet's account in the chart of accounts.")
            String accountCode) {

        static PaymentWalletResponse of(UUID walletId, WalletSummary wallet) {
            if (walletId == null) {
                return null;
            }
            return wallet == null
                    ? new PaymentWalletResponse(walletId, null, null, null)
                    : new PaymentWalletResponse(
                            wallet.id(), wallet.holderName(), wallet.accountId(), wallet.accountCode());
        }
    }

    /**
     * The return of a payment, whole. {@code holdId} names the hold that kept the net of a completed payment apart
     * (none when the net was zero) and {@code entryId} the entry that took it back to the rail (or, for an unapplied
     * payment, the entry from 2600); {@code chargesAmount} is what the organization gives back of what it charged,
     * and {@code chargesEntryId} the entry that gives it back; {@code rejectionReason} says why the rail refused it.
     */
    public record ReturnResponse(
            @Schema(description = "The return's identifier.")
            UUID id,

            @Schema(
                    description = "Where the return stands. `pending`: waiting for the simulated rail's answer, with"
                            + " its money set apart; `completed`: the rail settled it and the money went back to the payer;"
                            + " `rejected`: the rail refused it, its hold, if it had one, was released, and the payment may be"
                            + " returned again.")
            ReturnStatus status,

            @Schema(
                    description = "Why the payment goes back to its payer; it travels to the simulated rail with the"
                            + " return. `requested_by_holder`: the wallet's holder asked for it; `not_recognized`: the holder"
                            + " does not recognize the payment; `duplicate_payment`: the payer paid the same thing twice;"
                            + " `suspected_fraud`: the payment looks fraudulent; `wallet_closed`: the wallet was closed when"
                            + " the money arrived (an unapplied payment); `other`: another reason.")
            ReturnReason reason,

            @Schema(
                    description = "The payment's whole amount, which goes back to the payer, in the minor unit of its"
                            + " currency.")
            long amount,

            @Schema(description = "The currency, by its ISO 4217 code.")
            String currency,

            @Schema(description = "When the return was asked for.")
            Instant requestedAt,

            @Schema(description = "Who asked for the return: a member's or an API token's identifier.")
            UUID requestedBy,

            @Schema(
                    description = "The kind of actor `requestedBy` is. `person`: a member signed in to the panel;"
                            + " `token`: an API token of the organization; `system`: the ledger itself.")
            ActorKind requestedByKind,

            @Schema(description = "When the simulated rail's answer resolved the return; null while it is pending.")
            Instant resolvedAt,

            @Schema(
                    description = "Why the simulated rail refused the return; null unless it is rejected."
                            + " `AC03` and `AC04`: not used for returns; `AM02`: the amount is missing, not positive or more"
                            + " than the rail has left to give back of the payment; `AM03`: the currency is not COP; `AM05`:"
                            + " the return's message identifier was already used with other content; `AB05` and `AB06`: not"
                            + " used for returns; `MS03`: any other reason.")
            StatusReason rejectionReason,

            @Schema(
                    description =
                            "The hold that keeps the wallet's net apart until the simulated rail answers; null"
                                    + " for an unapplied payment, whose money waits in account 2600, and when the net was zero.")
            UUID holdId,

            @Schema(
                    description = "The entry that took the money back from where it waited: the capture of the hold"
                            + " into the rail's clearing account (1100), or for an unapplied payment the entry from 2600. Null"
                            + " until the return is completed, and when the net was zero.")
            UUID entryId,

            @Schema(
                    description = "What the organization gives back of what it charged the payment, in the minor unit"
                            + " of its currency; 0 for an unapplied payment and when nothing was charged.")
            long chargesAmount,

            @Schema(
                    description = "The entry that gave back what the organization charged, from the accounts the"
                            + " charges went to (4100, 2400, 2500) into 1100; null until the return is completed, and when"
                            + " `chargesAmount` is 0.")
            UUID chargesEntryId) {

        static ReturnResponse of(PaymentReturn paymentReturn) {
            return paymentReturn == null
                    ? null
                    : new ReturnResponse(
                            paymentReturn.id(),
                            paymentReturn.status(),
                            paymentReturn.reason(),
                            paymentReturn.amount(),
                            paymentReturn.currency(),
                            paymentReturn.requestedAt(),
                            paymentReturn.requestedBy(),
                            Actors.kindOf(paymentReturn.requestedBy()),
                            paymentReturn.resolvedAt(),
                            paymentReturn.rejectionReason(),
                            paymentReturn.holdId(),
                            paymentReturn.entryId(),
                            paymentReturn.chargesAmount(),
                            paymentReturn.chargesEntryId());
        }
    }

    /**
     * One charge of a payment, as it was written when the payment was credited: a fee, the VAT on the fee, or a
     * withholding (with its tax and the rule's name). Rates are thousandths of a percent; {@code calculatedAmount} is
     * what the rate gave and {@code amount} what was charged, less when the charges did not fit in the payment.
     */
    public record ChargeResponse(
            @Schema(
                    description = "The charge's place among the payment's charges, from 1: the fee, then its VAT,"
                            + " then the withholdings.")
            int number,

            @Schema(
                    description = "What the charge is. `fee`: the fee, credited to fee income (4100); `vat`: the VAT"
                            + " on the fee, credited to VAT payable (2400); `withholding`: a withholding, credited to"
                            + " withholdings payable (2500).")
            ChargeConcept concept,

            @Schema(
                    description = "The tax a withholding is withheld on account of, as its rule labels it; null for"
                            + " the fee and its VAT. `income`: income tax; `vat`: VAT; `ica`: ICA.")
            WithholdingTax tax,

            @Schema(
                    description = "The name of the withholding rule, as it was when applied; null for the fee and"
                            + " its VAT.")
            String name,

            @Schema(
                    description = "What the rate applied to, in the minor unit of its currency: the payment's amount"
                            + " for the fee and the withholdings, the fee charged for the VAT.")
            long base,

            @Schema(description = "The rate applied to `base`, in thousandths of a percent (1200 is 1.2 %).")
            int rate,

            @Schema(
                    description = "The fee's fixed part, added to what its rate gave, in the minor unit of its"
                            + " currency; null for the VAT and the withholdings.")
            Long fixedAmount,

            @Schema(
                    description = "The fee's minimum, in the minor unit of its currency; null when the fee has none,"
                            + " and for the VAT and the withholdings.")
            Long minimumAmount,

            @Schema(
                    description = "The fee's maximum, in the minor unit of its currency; null when the fee has none,"
                            + " and for the VAT and the withholdings.")
            Long maximumAmount,

            @Schema(
                    description = "What the rate gave, rounded half up, in the minor unit of its currency; for the"
                            + " fee, plus its fixed part and kept within its minimum and maximum.")
            long calculatedAmount,

            @Schema(
                    description = "What was charged, in the minor unit of its currency: `calculatedAmount`, or less"
                            + " when the charges did not fit in the payment (the withholdings are taken first, then the fee"
                            + " shrinks with its VAT). A charge of 0 leaves no line in the payment's entry.")
            long amount,

            @Schema(
                    description = "The version of the price the charge came from: a version of the fee, of the VAT"
                            + " rate or of the withholding rule.")
            UUID versionId,

            @Schema(description = "The withholding rule the charge came from; null for the fee and its VAT.")
            UUID ruleId) {

        static ChargeResponse of(Charge charge) {
            return new ChargeResponse(
                    charge.number(),
                    charge.concept(),
                    charge.tax(),
                    charge.name(),
                    charge.base(),
                    charge.rate(),
                    charge.fixedAmount(),
                    charge.minimumAmount(),
                    charge.maximumAmount(),
                    charge.calculatedAmount(),
                    charge.amount(),
                    charge.versionId(),
                    charge.ruleId());
        }
    }

    /**
     * What a payment credited to a wallet was charged: {@code amount} equals {@code net} plus {@code charged}. Its net
     * stays apart for {@code releaseDelaySeconds} (zero: available at once). {@code undoneAt} and {@code undoneBy} (the
     * return) are set when a completed return undid the charges.
     */
    public record PaymentChargesResponse(
            @Schema(
                    description = "The payment's amount, in the minor unit of its currency; it equals `net` plus"
                            + " `charged`.")
            long amount,

            @Schema(
                    description = "What the organization charged, in the minor unit of its currency: the sum of the"
                            + " charges.")
            long charged,

            @Schema(description = "What the wallet kept after the charges, in the minor unit of its currency.")
            long net,

            @Schema(description = "The currency, by its ISO 4217 code.")
            String currency,

            @Schema(
                    description = "When the payment was credited to the wallet; the prices in force then are the ones"
                            + " applied.")
            Instant creditedAt,

            @Schema(
                    description =
                            "How long the release schedule keeps the net apart after the payment is credited,"
                                    + " in seconds: 0 (available at once) or from 60 to 2,592,000. Always 0 on a customer's wallet.")
            long releaseDelaySeconds,

            @Schema(
                    description = "The charges, the fee first, then its VAT, then the withholdings; a charge of 0 is"
                            + " listed too. Empty on a customer's wallet, and when no fee was in force and no withholding"
                            + " rule was on.")
            List<ChargeResponse> items,

            @Schema(description = "When a completed return undid the charges; null until then.")
            Instant undoneAt,

            @Schema(description = "The identifier of the return that undid the charges; null until then.")
            UUID undoneBy) {

        static PaymentChargesResponse of(ChargeSet set) {
            return set == null
                    ? null
                    : new PaymentChargesResponse(
                            set.amount(),
                            set.charged(),
                            set.net(),
                            set.currency(),
                            set.creditedAt(),
                            set.releaseDelay().toSeconds(),
                            set.charges().stream().map(ChargeResponse::of).toList(),
                            set.undoneAt(),
                            set.undoneBy());
        }
    }

    /**
     * An incoming payment. {@code amount} is null only when a rejected order's amount could not be read;
     * {@code reason} says why a rejected or failed payment is so; {@code entryId} names the entry that recorded
     * what the rail settled; {@code latestReturn} is its latest return. {@code orderedAt} is when the rail accepted the
     * payer's order, {@code receivedAt} when the order reached the ledger. {@code charges} is what it was charged when
     * it was credited to a wallet (null for unapplied payments and those credited before charges existed);
     * {@code availableAt} is when its net became or becomes available (null when nothing reached a wallet), and
     * {@code releaseHoldId} the hold of the release schedule that keeps the net apart until then. {@code refundedAmount}
     * is what its completed refunds gave back and {@code refundPendingAmount} what its refunds waiting for the rail keep
     * apart; together they never exceed {@code amount}.
     */
    public record PaymentResponse(
            @Schema(description = "The payment's identifier.")
            UUID id,

            @Schema(
                    description = "Where the payment stands. `received`: never seen, as the ledger decides a payment"
                            + " in the transaction that records it; `accepted`: waiting for the simulated rail to settle it;"
                            + " `rejected`: the ledger refused it, `reason` says why, and no money moved; `completed`:"
                            + " settled and credited to the wallet; `unapplied`: settled, but the wallet was closed, so the"
                            + " money waits in account 2600 to go back; `failed`: the rail did not settle it, `reason` says"
                            + " why; `returned`: a completed return gave the money back to the payer.")
            PaymentStatus status,

            @Schema(
                    description = "Why the payment was rejected or failed; null for any other status."
                            + " `AC03`: the key or the account does not name a wallet of the receiving participant;"
                            + " `AC04`: the wallet is closed; `AM02`: the amount is missing, not positive or over the limit"
                            + " of an instant payment; `AM03`: the currency is not COP; `AM05`: an identifier already used"
                            + " with other content; `AB05`: the receiving participant did not answer in time; `AB06`: the"
                            + " rail did not finish in time; `MS03`: any other reason.")
            StatusReason reason,

            @Schema(
                    description = "The payment's amount, in the minor unit of its currency; null only for a rejected"
                            + " payment whose amount could not be read.")
            Long amount,

            @Schema(
                    description = "The currency, by its ISO 4217 code: COP for every payment the ledger accepted; a"
                            + " rejected one keeps what the transfer said, which may be empty.")
            String currency,

            @Schema(description = "Who paid, as the simulated rail delivered it.")
            PayerResponse payer,

            @Schema(description = "The key the payer paid to, as the transfer named it.")
            PaymentKeyResponse key,

            @Schema(
                    description = "The reference the transfer carried, such as a dynamic QR code's; null when it"
                            + " carried none.")
            String reference,

            @Schema(
                    description = "The wallet the key named; null when the key was not an active key of one of the"
                            + " organization's wallets.")
            PaymentWalletResponse wallet,

            @Schema(
                    description = "The entry that recorded what the simulated rail settled, crediting the wallet or,"
                            + " for an unapplied payment, account 2600; null unless the payment is completed, unapplied or"
                            + " returned.")
            UUID entryId,

            @Schema(
                    description = "The transaction's identifier at the simulated rail, unique among the"
                            + " organization's payments.")
            String railTransactionId,

            @Schema(description = "The end-to-end identifier the transfer carried; empty when it carried none.")
            String endToEndId,

            @Schema(
                    description = "When the simulated rail accepted the payer's order; null when the transfer did not"
                            + " carry that time, or carried one that could not be read.")
            Instant orderedAt,

            @Schema(description = "When the transfer reached the ledger.")
            Instant receivedAt,

            @Schema(description = "When the ledger accepted or rejected the payment.")
            Instant decidedAt,

            @Schema(
                    description = "When the ledger recorded what the simulated rail settled; null unless the payment"
                            + " is completed, unapplied or returned.")
            Instant settledAt,

            @Schema(description = "When the payment failed; null unless it is failed.")
            Instant failedAt,

            @Schema(
                    description =
                            "When a completed return gave the money back; null unless the payment is" + " returned.")
            Instant returnedAt,

            @Schema(
                    description = "What the payment was charged when it was credited to a wallet; null when its"
                            + " money reached no wallet, and for payments credited before charges existed.")
            PaymentChargesResponse charges,

            @Schema(
                    description = "When the payment's net became or becomes available in the wallet, once its"
                            + " release schedule lets it go; null when nothing reached a wallet.")
            Instant availableAt,

            @Schema(
                    description = "The hold of the release schedule that keeps the net apart until `availableAt`;"
                            + " null when nothing was kept apart.")
            UUID releaseHoldId,

            @Schema(
                    description = "The payment's return: the pending or completed one, or else the last one rejected;"
                            + " null when it has none.")
            ReturnResponse latestReturn,

            @Schema(description = "What the payment's completed refunds gave back, in the minor unit of its currency.")
            long refundedAmount,

            @Schema(
                    description = "What the payment's refunds waiting for the simulated rail keep apart, in the minor"
                            + " unit of its currency. With `refundedAmount`, it never exceeds `amount`.")
            long refundPendingAmount) {

        static PaymentResponse of(PaymentDetail detail) {
            IncomingPayment payment = detail.payment();
            return new PaymentResponse(
                    payment.id(),
                    payment.status(),
                    payment.reason(),
                    payment.amount(),
                    payment.currency(),
                    new PayerResponse(
                            payment.debtorName(), Masks.masked(payment.debtorAccount()), payment.debtorParticipant()),
                    PaymentKeyResponse.of(payment.keyType(), payment.keyValue()),
                    payment.reference(),
                    PaymentWalletResponse.of(payment.walletId(), detail.wallet()),
                    payment.entryId(),
                    payment.railTransactionId(),
                    payment.endToEndId(),
                    payment.orderedAt(),
                    payment.receivedAt(),
                    payment.decidedAt(),
                    payment.settledAt(),
                    payment.failedAt(),
                    payment.returnedAt(),
                    PaymentChargesResponse.of(detail.charges()),
                    availableAt(detail),
                    payment.releaseHoldId(),
                    ReturnResponse.of(detail.latestReturn()),
                    detail.refunds().completed(),
                    detail.refunds().pending());
        }

        /** A payment credited to a wallet before release schedules existed was available at once, when credited. */
        private static Instant availableAt(PaymentDetail detail) {
            IncomingPayment payment = detail.payment();
            if (payment.availableAt() != null) {
                return payment.availableAt();
            }
            boolean credited = payment.status() == PaymentStatus.COMPLETED
                    || (payment.status() == PaymentStatus.RETURNED
                            && detail.latestReturn() != null
                            && detail.latestReturn().fromStatus() == PaymentStatus.COMPLETED);
            return credited ? payment.settledAt() : null;
        }
    }

    /** {@code nextCursor} is null on the last page; pass it as {@code cursor} to get the next one. */
    public record PaymentPageResponse(
            @Schema(description = "The page's payments, newest first.")
            List<PaymentResponse> items,

            @Schema(description = "The cursor of the next page, passed back as `cursor`; null on the last page.")
            String nextCursor) {}

    /**
     * A refund of part or all of a payment, through the rail. {@code holdId} names the hold that keeps its money apart in
     * the wallet until the rail answers, and {@code entryId} the capture of that hold into the rail's clearing account
     * once the rail settled it; {@code rejectionReason} says why the rail refused it. The payment's charges stay.
     */
    public record RefundResponse(
            @Schema(description = "The refund's identifier.")
            UUID id,

            @Schema(description = "The identifier of the payment it refunds.")
            UUID paymentId,

            @Schema(
                    description = "Where the refund stands. `pending`: waiting for the simulated rail's answer, with"
                            + " its amount set apart in the wallet; `completed`: the rail settled it and the money went back"
                            + " to the payer; `rejected`: the rail refused it and its hold was released.")
            RefundStatus status,

            @Schema(
                    description = "Why the organization refunds the payment; it travels to the simulated rail with"
                            + " the refund. `requested_by_payer`: the payer asked for it; `goods_returned`: the goods were"
                            + " returned; `order_cancelled`: the order was cancelled; `overpayment`: the payer paid too much;"
                            + " `other`: another reason.")
            RefundReason reason,

            @Schema(description = "The amount that goes back to the payer, in the minor unit of its currency.")
            long amount,

            @Schema(description = "The currency, by its ISO 4217 code.")
            String currency,

            @Schema(description = "When the refund was asked for.")
            Instant requestedAt,

            @Schema(description = "Who asked for the refund: a member's or an API token's identifier.")
            UUID requestedBy,

            @Schema(
                    description = "The kind of actor `requestedBy` is. `person`: a member signed in to the panel;"
                            + " `token`: an API token of the organization; `system`: the ledger itself.")
            ActorKind requestedByKind,

            @Schema(description = "When the simulated rail's answer resolved the refund; null while it is pending.")
            Instant resolvedAt,

            @Schema(
                    description = "Why the simulated rail refused the refund; null unless it is rejected."
                            + " `AC03` and `AC04`: not used for refunds; `AM02`: the amount is missing, not positive or more"
                            + " than the rail has left to give back of the payment; `AM03`: the currency is not COP; `AM05`:"
                            + " the refund's message identifier was already used with other content; `AB05` and `AB06`: not"
                            + " used for refunds; `MS03`: any other reason.")
            StatusReason rejectionReason,

            @Schema(
                    description = "The hold that keeps the refund's amount apart in the wallet until the simulated"
                            + " rail answers.")
            UUID holdId,

            @Schema(
                    description = "The entry that captured the hold into the rail's clearing account (1100); null"
                            + " unless the refund is completed.")
            UUID entryId) {

        static RefundResponse of(PaymentRefund refund) {
            return new RefundResponse(
                    refund.id(),
                    refund.paymentId(),
                    refund.status(),
                    refund.reason(),
                    refund.amount(),
                    refund.currency(),
                    refund.requestedAt(),
                    refund.requestedBy(),
                    Actors.kindOf(refund.requestedBy()),
                    refund.resolvedAt(),
                    refund.rejectionReason(),
                    refund.holdId(),
                    refund.entryId());
        }
    }

    public record RefundListResponse(
            @Schema(description = "The payment's refunds, oldest first.")
            List<RefundResponse> items) {}

    /**
     * A payment key of a wallet; {@code refusal} says why the rail did not take it (taken, no_answer). A document key's
     * value is the holder's document, masked whoever asks (ADR 180); its QR code carries it whole, to be paid to.
     */
    public record KeyResponse(
            @Schema(description = "The key's identifier.") UUID id,

            @Schema(description = "The identifier of the wallet the key belongs to.")
            UUID walletId,

            @Schema(
                    description = "The kind of key. `document`: the holder's identity document number; `mobile`: a"
                            + " mobile number, 10 digits that start with 3; `email`: an email address, in lower case;"
                            + " `alphanumeric`: @, up to ten letters or digits of the holder's name, and four random ones;"
                            + " `merchant_code`: 10 random digits, for a merchant's wallet only.")
            KeyType type,

            @Schema(
                    description = "The key's value; a `document` key's value is masked: four asterisks and its last"
                            + " characters (at most four, and never more than half).")
            String value,

            @Schema(
                    description = "Where the key stands. `pending`: the simulated rail is registering it; `active`:"
                            + " the ledger and the rail both have it, and only an active key receives payments;"
                            + " `cancelling`: the rail is taking it out of its directory, and no payment reaches it;"
                            + " `cancelled`: neither has it any more; `refused`: the rail did not take it, and `refusal`"
                            + " says why.")
            KeyStatus status,

            @Schema(description = "When the key was created.")
            Instant createdAt,

            @Schema(description = "Who registered the key: a member's or an API token's identifier.")
            UUID createdBy,

            @Schema(
                    description = "The kind of actor `createdBy` is. `person`: a member signed in to the panel;"
                            + " `token`: an API token of the organization; `system`: the ledger itself.")
            ActorKind createdByKind,

            @Schema(description = "When the simulated rail registered the key; null for a pending or refused key.")
            Instant activatedAt,

            @Schema(description = "When the key was cancelled; null unless it is cancelled.")
            Instant cancelledAt,

            @Schema(
                    description = "Why the simulated rail did not take the key; null unless it is refused. `taken`:"
                            + " the rail's directory gives it to another account; `no_answer`: the rail did not answer, and"
                            + " the key was taken out of its directory.",
                    allowableValues = {"taken", "no_answer"})
            String refusal) {

        static KeyResponse of(WalletKey key) {
            return new KeyResponse(
                    key.id(),
                    key.walletId(),
                    key.type(),
                    key.type() == KeyType.DOCUMENT ? Masks.masked(key.value()) : key.value(),
                    key.status(),
                    key.createdAt(),
                    key.createdBy(),
                    Actors.kindOf(key.createdBy()),
                    key.activatedAt(),
                    key.cancelledAt(),
                    key.refusal());
        }
    }

    public record KeyListResponse(
            @Schema(description = "The wallet's keys, newest first, whatever their status.")
            List<KeyResponse> items) {}

    /**
     * A QR code for a wallet's key, for the simulated rail only. {@code content} is what the image encodes; a
     * dynamic code also carries {@code amount} and {@code reference}.
     */
    public record QrCodeResponse(
            @Schema(
                    description = "Whether the code carries an amount. `dynamic`: the key, an amount and a reference;"
                            + " `static`: the key alone, and the payer types the amount.",
                    allowableValues = {"dynamic", "static"})
            String kind,

            @Schema(
                    description = "The text a QR image encodes, for the simulated rail only: data objects of a"
                            + " two-digit identifier, a two-digit length and a value, closed by a CRC-16 checksum (63). They"
                            + " carry the format (00, and 01: 11 static or 12 dynamic), the key under the simulator's own"
                            + " identifier (26), the category (52), the currency (53: 170), the amount in pesos with two"
                            + " decimals (54, dynamic only), the country (58: CO), the name (59), the city (60) and the"
                            + " reference (62, dynamic only).")
            String content,

            @Schema(description = "The key's identifier.") UUID keyId,

            @Schema(
                    description = "The kind of key. `document`: the holder's identity document number; `mobile`: a"
                            + " mobile number, 10 digits that start with 3; `email`: an email address, in lower case;"
                            + " `alphanumeric`: @, up to ten letters or digits of the holder's name, and four random ones;"
                            + " `merchant_code`: 10 random digits, for a merchant's wallet only.")
            KeyType keyType,

            @Schema(
                    description = "The key's value, whole, as the code carries it: a `document` key's value is not"
                            + " masked here.")
            String keyValue,

            @Schema(
                    description = "The amount the payer pays, in the minor unit of its currency; null for a static"
                            + " code.")
            Long amount,

            @Schema(description = "The currency, by its ISO 4217 code: always COP.")
            String currency,

            @Schema(
                    description = "The reference the code carries to the ledger with the payment: the one asked for,"
                            + " or `QR-` and 8 generated characters; null for a static code.")
            String reference,

            @Schema(
                    description = "The name the code carries: the wallet holder's name in printable ASCII without"
                            + " accents, cut to 25 characters, or `NA` when nothing is left.")
            String merchantName,

            @Schema(
                    description = "The city the code carries, in printable ASCII and at most 15 characters: Medellin"
                            + " unless the ledger is configured otherwise.")
            String merchantCity,

            @Schema(
                    description =
                            "The merchant category the code carries: four digits, `0000` when none was asked" + " for.")
            String merchantCategory) {

        static QrCodeResponse of(QrCode code) {
            return new QrCodeResponse(
                    code.dynamic() ? "dynamic" : "static",
                    code.content(),
                    code.key().id(),
                    code.key().type(),
                    code.key().value(),
                    code.amount(),
                    "COP",
                    code.reference(),
                    code.merchantName(),
                    code.merchantCity(),
                    code.merchantCategory());
        }
    }
}
