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
    public record PayerResponse(String name, String account, String participant) {}

    /** The key the payer paid to, as the rail delivered it; a document's value is masked, whoever asks (ADR 180). */
    public record PaymentKeyResponse(String type, String value) {

        static PaymentKeyResponse of(String type, String value) {
            return new PaymentKeyResponse(type, KeyType.DOCUMENT.code().equals(type) ? Masks.masked(value) : value);
        }
    }

    /** The wallet a payment named; {@code holderName} is its holder's. */
    public record PaymentWalletResponse(UUID id, String holderName, UUID accountId, String accountCode) {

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
            UUID id,
            ReturnStatus status,
            ReturnReason reason,
            long amount,
            String currency,
            Instant requestedAt,
            UUID requestedBy,
            ActorKind requestedByKind,
            Instant resolvedAt,
            StatusReason rejectionReason,
            UUID holdId,
            UUID entryId,
            long chargesAmount,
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
            int number,
            ChargeConcept concept,
            WithholdingTax tax,
            String name,
            long base,
            int rate,
            Long fixedAmount,
            Long minimumAmount,
            Long maximumAmount,
            long calculatedAmount,
            long amount,
            UUID versionId,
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
            long amount,
            long charged,
            long net,
            String currency,
            Instant creditedAt,
            long releaseDelaySeconds,
            List<ChargeResponse> items,
            Instant undoneAt,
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
     * An incoming payment. {@code amount} is empty only when a rejected order's amount could not be read;
     * {@code reason} says why a rejected or failed payment is so; {@code entryId} names the entry that recorded
     * what the rail settled; {@code return} is its latest return. {@code orderedAt} is when the rail accepted the
     * payer's order, {@code receivedAt} when the order reached the ledger. {@code charges} is what it was charged when
     * it was credited to a wallet (empty for unapplied payments and those credited before charges existed);
     * {@code availableAt} is when its net became or becomes available (empty when nothing reached a wallet), and
     * {@code releaseHoldId} the hold of the release schedule that keeps the net apart until then. {@code refundedAmount}
     * is what its completed refunds gave back and {@code refundPendingAmount} what its refunds waiting for the rail keep
     * apart; together they never exceed {@code amount}.
     */
    public record PaymentResponse(
            UUID id,
            PaymentStatus status,
            StatusReason reason,
            Long amount,
            String currency,
            PayerResponse payer,
            PaymentKeyResponse key,
            String reference,
            PaymentWalletResponse wallet,
            UUID entryId,
            String railTransactionId,
            String endToEndId,
            Instant orderedAt,
            Instant receivedAt,
            Instant decidedAt,
            Instant settledAt,
            Instant failedAt,
            Instant returnedAt,
            PaymentChargesResponse charges,
            Instant availableAt,
            UUID releaseHoldId,
            ReturnResponse latestReturn,
            long refundedAmount,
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

    /** {@code nextCursor} is absent on the last page; pass it as {@code cursor} to get the next one. */
    public record PaymentPageResponse(List<PaymentResponse> items, String nextCursor) {}

    /**
     * A refund of part or all of a payment, through the rail. {@code holdId} names the hold that keeps its money apart in
     * the wallet until the rail answers, and {@code entryId} the capture of that hold into the rail's clearing account
     * once the rail settled it; {@code rejectionReason} says why the rail refused it. The payment's charges stay.
     */
    public record RefundResponse(
            UUID id,
            UUID paymentId,
            RefundStatus status,
            RefundReason reason,
            long amount,
            String currency,
            Instant requestedAt,
            UUID requestedBy,
            ActorKind requestedByKind,
            Instant resolvedAt,
            StatusReason rejectionReason,
            UUID holdId,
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

    public record RefundListResponse(List<RefundResponse> items) {}

    /**
     * A payment key of a wallet; {@code refusal} says why the rail did not take it (taken, no_answer). A document key's
     * value is the holder's document, masked whoever asks (ADR 180); its QR code carries it whole, to be paid to.
     */
    public record KeyResponse(
            UUID id,
            UUID walletId,
            KeyType type,
            String value,
            KeyStatus status,
            Instant createdAt,
            UUID createdBy,
            ActorKind createdByKind,
            Instant activatedAt,
            Instant cancelledAt,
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

    public record KeyListResponse(List<KeyResponse> items) {}

    /**
     * A QR code for a wallet's key, for the simulated rail only. {@code content} is what the image encodes; a
     * dynamic code also carries {@code amount} and {@code reference}.
     */
    public record QrCodeResponse(
            String kind,
            String content,
            UUID keyId,
            KeyType keyType,
            String keyValue,
            Long amount,
            String currency,
            String reference,
            String merchantName,
            String merchantCity,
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
