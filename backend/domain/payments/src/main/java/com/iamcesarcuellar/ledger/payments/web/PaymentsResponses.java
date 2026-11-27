package com.iamcesarcuellar.ledger.payments.web;

import com.iamcesarcuellar.ledger.accounts.WalletSummary;
import com.iamcesarcuellar.ledger.payments.KeyStatus;
import com.iamcesarcuellar.ledger.payments.KeyType;
import com.iamcesarcuellar.ledger.payments.PaymentStatus;
import com.iamcesarcuellar.ledger.payments.ReturnReason;
import com.iamcesarcuellar.ledger.payments.ReturnStatus;
import com.iamcesarcuellar.ledger.payments.StatusReason;
import com.iamcesarcuellar.ledger.payments.internal.IncomingPayment;
import com.iamcesarcuellar.ledger.payments.internal.PaymentQueryService.PaymentDetail;
import com.iamcesarcuellar.ledger.payments.internal.PaymentReturn;
import com.iamcesarcuellar.ledger.payments.internal.QrService.QrCode;
import com.iamcesarcuellar.ledger.payments.internal.WalletKey;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Response bodies of the payments endpoints. Amounts are integers of each currency's minor unit (centavos for COP). */
public final class PaymentsResponses {

    private PaymentsResponses() {
    }

    /** Who paid, as the rail delivered it: the payer's name and account, and the participant that sent the money. */
    public record PayerResponse(String name, String account, String participant) {
    }

    /** The key the payer paid to, as the rail delivered it. */
    public record PaymentKeyResponse(String type, String value) {
    }

    /** The wallet a payment named; {@code holderName} is its holder's. */
    public record PaymentWalletResponse(UUID id, String holderName, UUID accountId, String accountCode) {

        static PaymentWalletResponse of(UUID walletId, WalletSummary wallet) {
            if (walletId == null) {
                return null;
            }
            return wallet == null ? new PaymentWalletResponse(walletId, null, null, null)
                    : new PaymentWalletResponse(wallet.id(), wallet.holderName(), wallet.accountId(), wallet.accountCode());
        }
    }

    /**
     * The return of a payment. {@code holdId} names the hold that kept a completed payment's money apart;
     * {@code entryId} the entry that gave it back; {@code rejectionReason} why the rail refused it.
     */
    public record ReturnResponse(UUID id, ReturnStatus status, ReturnReason reason, long amount, String currency,
            Instant requestedAt, UUID requestedBy, Instant resolvedAt, StatusReason rejectionReason, UUID holdId,
            UUID entryId) {

        static ReturnResponse of(PaymentReturn paymentReturn) {
            return paymentReturn == null ? null : new ReturnResponse(paymentReturn.id(), paymentReturn.status(),
                    paymentReturn.reason(), paymentReturn.amount(), paymentReturn.currency(), paymentReturn.requestedAt(),
                    paymentReturn.requestedBy(), paymentReturn.resolvedAt(), paymentReturn.rejectionReason(),
                    paymentReturn.holdId(), paymentReturn.entryId());
        }
    }

    /**
     * An incoming payment. {@code amount} is empty only when a rejected order's amount could not be read;
     * {@code reason} says why a rejected or failed payment is so; {@code entryId} names the entry that recorded
     * what the rail settled; {@code return} is its latest return. {@code orderedAt} is when the rail accepted the
     * payer's order, {@code receivedAt} when the order reached the ledger.
     */
    public record PaymentResponse(UUID id, PaymentStatus status, StatusReason reason, Long amount, String currency,
            PayerResponse payer, PaymentKeyResponse key, String reference, PaymentWalletResponse wallet, UUID entryId,
            String railTransactionId, String endToEndId, Instant orderedAt, Instant receivedAt, Instant decidedAt,
            Instant settledAt, Instant failedAt, Instant returnedAt, ReturnResponse latestReturn) {

        static PaymentResponse of(PaymentDetail detail) {
            IncomingPayment payment = detail.payment();
            return new PaymentResponse(payment.id(), payment.status(), payment.reason(), payment.amount(), payment.currency(),
                    new PayerResponse(payment.debtorName(), payment.debtorAccount(), payment.debtorParticipant()),
                    new PaymentKeyResponse(payment.keyType(), payment.keyValue()), payment.reference(),
                    PaymentWalletResponse.of(payment.walletId(), detail.wallet()), payment.entryId(),
                    payment.railTransactionId(), payment.endToEndId(), payment.orderedAt(), payment.receivedAt(),
                    payment.decidedAt(), payment.settledAt(), payment.failedAt(), payment.returnedAt(),
                    ReturnResponse.of(detail.latestReturn()));
        }
    }

    /** {@code nextCursor} is absent on the last page; pass it as {@code cursor} to get the next one. */
    public record PaymentPageResponse(List<PaymentResponse> items, String nextCursor) {
    }

    /** A payment key of a wallet; {@code refusal} says why the rail did not take it (taken, no_answer). */
    public record KeyResponse(UUID id, UUID walletId, KeyType type, String value, KeyStatus status, Instant createdAt,
            UUID createdBy, Instant activatedAt, Instant cancelledAt, String refusal) {

        static KeyResponse of(WalletKey key) {
            return new KeyResponse(key.id(), key.walletId(), key.type(), key.value(), key.status(), key.createdAt(),
                    key.createdBy(), key.activatedAt(), key.cancelledAt(), key.refusal());
        }
    }

    public record KeyListResponse(List<KeyResponse> items) {
    }

    /**
     * A QR code for a wallet's key, for the simulated rail only. {@code content} is what the image encodes; a
     * dynamic code also carries {@code amount} and {@code reference}.
     */
    public record QrCodeResponse(String kind, String content, UUID keyId, KeyType keyType, String keyValue, Long amount,
            String currency, String reference, String merchantName, String merchantCity, String merchantCategory) {

        static QrCodeResponse of(QrCode code) {
            return new QrCodeResponse(code.dynamic() ? "dynamic" : "static", code.content(), code.key().id(),
                    code.key().type(), code.key().value(), code.amount(), "COP", code.reference(), code.merchantName(),
                    code.merchantCity(), code.merchantCategory());
        }
    }
}
