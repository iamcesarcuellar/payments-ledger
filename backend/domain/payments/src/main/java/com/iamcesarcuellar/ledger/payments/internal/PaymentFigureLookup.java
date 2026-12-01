package com.iamcesarcuellar.ledger.payments.internal;

import com.iamcesarcuellar.ledger.payments.PaymentFigures;
import com.iamcesarcuellar.ledger.pricing.Charge;
import com.iamcesarcuellar.ledger.pricing.ChargeConcept;
import com.iamcesarcuellar.ledger.pricing.ChargeSet;
import com.iamcesarcuellar.ledger.pricing.Charges;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Payments' side of {@link PaymentFigures}: its own tables in explicit SQL, and the charges through pricing's entry point. */
@Service
public class PaymentFigureLookup implements PaymentFigures {

    private final JdbcClient jdbc;
    private final Charges charges;

    public PaymentFigureLookup(JdbcClient jdbc, Charges charges) {
        this.jdbc = jdbc;
        this.charges = charges;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, Credited> payments(UUID organizationId, Collection<UUID> paymentIds) {
        Map<UUID, Credited> found = new HashMap<>();
        if (paymentIds.isEmpty()) {
            return found;
        }
        record Payment(UUID id, String railTransactionId, long amount, String currency, Instant settledAt) {}
        List<Payment> payments = jdbc.sql("""
                        SELECT id, rail_transaction_id, amount, currency, settled_at FROM payments.incoming_payments
                        WHERE organization_id = :organizationId AND id IN (:ids)""")
                .param("organizationId", organizationId)
                .param("ids", List.copyOf(paymentIds))
                .query((rs, row) -> {
                    OffsetDateTime settled = rs.getObject("settled_at", OffsetDateTime.class);
                    return new Payment(
                            rs.getObject("id", UUID.class),
                            rs.getString("rail_transaction_id"),
                            rs.getLong("amount"),
                            rs.getString("currency"),
                            settled == null ? null : settled.toInstant());
                })
                .list();
        Map<UUID, ChargeSet> sets = charges.find(organizationId, List.copyOf(paymentIds));
        for (Payment payment : payments) {
            ChargeSet set = sets.get(payment.id());
            long fee = 0;
            long vat = 0;
            long withholdings = 0;
            long net = payment.amount();
            Instant creditedAt = payment.settledAt();
            if (set != null) {
                for (Charge charge : set.charges()) {
                    if (charge.concept() == ChargeConcept.FEE) {
                        fee += charge.amount();
                    } else if (charge.concept() == ChargeConcept.VAT) {
                        vat += charge.amount();
                    } else {
                        withholdings += charge.amount();
                    }
                }
                net = set.net();
                creditedAt = set.creditedAt();
            }
            found.put(
                    payment.id(),
                    new Credited(
                            payment.id(),
                            payment.railTransactionId(),
                            payment.amount(),
                            fee,
                            vat,
                            withholdings,
                            net,
                            payment.currency(),
                            creditedAt));
        }
        return found;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, Returned> returns(UUID organizationId, Collection<UUID> returnIds) {
        Map<UUID, Returned> found = new HashMap<>();
        if (returnIds.isEmpty()) {
            return found;
        }
        jdbc.sql("""
                        SELECT id, payment_id, amount, charges_amount, status FROM payments.payment_returns
                        WHERE organization_id = :organizationId AND id IN (:ids)""")
                .param("organizationId", organizationId)
                .param("ids", List.copyOf(returnIds))
                .query((rs, row) -> found.put(
                        rs.getObject("id", UUID.class),
                        new Returned(
                                rs.getObject("id", UUID.class),
                                rs.getObject("payment_id", UUID.class),
                                rs.getLong("amount"),
                                rs.getLong("charges_amount"),
                                rs.getString("status"))))
                .list();
        return found;
    }

    @Override
    @Transactional(readOnly = true)
    public Map<UUID, Refunded> refunds(UUID organizationId, Collection<UUID> refundIds) {
        Map<UUID, Refunded> found = new HashMap<>();
        if (refundIds.isEmpty()) {
            return found;
        }
        jdbc.sql("""
                        SELECT id, payment_id, amount, status FROM payments.payment_refunds
                        WHERE organization_id = :organizationId AND id IN (:ids)""")
                .param("organizationId", organizationId)
                .param("ids", List.copyOf(refundIds))
                .query((rs, row) -> found.put(
                        rs.getObject("id", UUID.class),
                        new Refunded(
                                rs.getObject("id", UUID.class),
                                rs.getObject("payment_id", UUID.class),
                                rs.getLong("amount"),
                                rs.getString("status"))))
                .list();
        return found;
    }
}
