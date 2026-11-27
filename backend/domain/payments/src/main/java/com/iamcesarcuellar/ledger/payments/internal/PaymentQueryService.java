package com.iamcesarcuellar.ledger.payments.internal;

import com.iamcesarcuellar.ledger.accounts.WalletDirectory;
import com.iamcesarcuellar.ledger.accounts.WalletSummary;
import com.iamcesarcuellar.ledger.identity.ActiveOrganization;
import com.iamcesarcuellar.ledger.identity.Permission;
import com.iamcesarcuellar.ledger.payments.PaymentsProblems;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What the API shows of incoming payments: each with its wallet, its entry and its latest return. */
@Service
public class PaymentQueryService {

    /** A payment, the wallet it named (empty when its key was unknown) and its latest return (empty when none). */
    public record PaymentDetail(IncomingPayment payment, WalletSummary wallet, PaymentReturn latestReturn) {
    }

    /** A page of payments and, when more remain, the identifier the next page starts after. */
    public record PaymentPage(List<PaymentDetail> items, UUID nextAfter) {
    }

    private final PaymentRepository payments;
    private final ReturnRepository returns;
    private final WalletDirectory wallets;

    public PaymentQueryService(PaymentRepository payments, ReturnRepository returns, WalletDirectory wallets) {
        this.payments = payments;
        this.returns = returns;
        this.wallets = wallets;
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
        IncomingPayment payment = payments.find(organizationId, paymentId).orElseThrow(PaymentsProblems::paymentNotFound);
        return describe(organizationId, List.of(payment)).getFirst();
    }

    private List<PaymentDetail> describe(UUID organizationId, List<IncomingPayment> items) {
        Map<UUID, WalletSummary> named = wallets.find(organizationId,
                items.stream().map(IncomingPayment::walletId).filter(java.util.Objects::nonNull).distinct().toList());
        Map<UUID, PaymentReturn> latest = returns.latest(items.stream().map(IncomingPayment::id).toList());
        return items.stream()
                .map(payment -> new PaymentDetail(payment, payment.walletId() == null ? null : named.get(payment.walletId()),
                        latest.get(payment.id())))
                .toList();
    }
}
