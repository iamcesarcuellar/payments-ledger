package com.iamcesarcuellar.ledger.payments.internal;

import com.iamcesarcuellar.ledger.accounts.WalletDirectory;
import com.iamcesarcuellar.ledger.accounts.WalletSummary;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.payments.PaymentsProblems;
import com.iamcesarcuellar.ledger.pricing.ChargeSet;
import com.iamcesarcuellar.ledger.pricing.Charges;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What the API shows of incoming payments: each with its wallet, its entry, its charges and its latest return. */
@Service
public class PaymentQueryService {

    /**
     * A payment, the wallet it named (empty when its key was unknown), what it was charged (empty unless it was
     * credited to a wallet since charges exist), its latest return (empty when none) and what its refunds add up to,
     * completed and pending.
     */
    public record PaymentDetail(
            IncomingPayment payment,
            WalletSummary wallet,
            ChargeSet charges,
            PaymentReturn latestReturn,
            RefundRepository.Totals refunds) {}

    /** A page of payments and, when more remain, the identifier the next page starts after. */
    public record PaymentPage(List<PaymentDetail> items, UUID nextAfter) {}

    private final PaymentRepository payments;
    private final ReturnRepository returns;
    private final RefundRepository refunds;
    private final WalletDirectory wallets;
    private final Charges charges;

    public PaymentQueryService(
            PaymentRepository payments,
            ReturnRepository returns,
            RefundRepository refunds,
            WalletDirectory wallets,
            Charges charges) {
        this.payments = payments;
        this.returns = returns;
        this.refunds = refunds;
        this.wallets = wallets;
        this.charges = charges;
    }

    @Transactional(readOnly = true)
    public PaymentPage list(ActiveOrganization active, PaymentFilter filter, UUID after, int limit) {
        active.require(Permission.PAYMENTS_VIEW);
        List<IncomingPayment> rows = payments.page(active.organizationId(), filter, after, limit + 1);
        List<IncomingPayment> items = rows.size() <= limit ? rows : List.copyOf(rows.subList(0, limit));
        UUID nextAfter = rows.size() <= limit ? null : items.getLast().id();
        return new PaymentPage(describe(active.organizationId(), items), nextAfter);
    }

    @Transactional(readOnly = true)
    public PaymentDetail get(ActiveOrganization active, UUID paymentId) {
        active.require(Permission.PAYMENTS_VIEW);
        return detail(active.organizationId(), paymentId);
    }

    /** One payment as it stands now, for whoever has already checked the caller's permission. */
    @Transactional(readOnly = true)
    public PaymentDetail detail(UUID organizationId, UUID paymentId) {
        IncomingPayment payment =
                payments.find(organizationId, paymentId).orElseThrow(PaymentsProblems::paymentNotFound);
        return describe(organizationId, List.of(payment)).getFirst();
    }

    private List<PaymentDetail> describe(UUID organizationId, List<IncomingPayment> items) {
        Map<UUID, WalletSummary> named = wallets.find(
                organizationId,
                items.stream()
                        .map(IncomingPayment::walletId)
                        .filter(Objects::nonNull)
                        .distinct()
                        .toList());
        List<UUID> ids = items.stream().map(IncomingPayment::id).toList();
        Map<UUID, PaymentReturn> latest = returns.latest(ids);
        Map<UUID, ChargeSet> charged = charges.find(organizationId, ids);
        Map<UUID, RefundRepository.Totals> refunded = refunds.totals(ids);
        return items.stream()
                .map(payment -> new PaymentDetail(
                        payment,
                        payment.walletId() == null ? null : named.get(payment.walletId()),
                        charged.get(payment.id()),
                        latest.get(payment.id()),
                        refunded.getOrDefault(payment.id(), RefundRepository.Totals.NONE)))
                .toList();
    }
}
