package com.iamcesarcuellar.ledger.payments.internal;

import com.iamcesarcuellar.ledger.payments.RailReferences;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Payments' side of {@link RailReferences}, in explicit SQL over its own tables. A return's and a refund's identifier
 * before the rail is their own identifier without hyphens, as {@link PaymentReturnService} and
 * {@link PaymentRefundService} send it in the return message (RtrId).
 */
@Service
public class RailReferenceLookup implements RailReferences {

    private static final String INCOMING_PAYMENT = "incoming_payment";
    private static final String PAYMENT_RETURN = "payment_return";
    private static final String PAYMENT_REFUND = "payment_refund";
    private static final String HOLD = "hold";

    private final JdbcClient jdbc;

    public RailReferenceLookup(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> of(UUID organizationId, String originType, UUID originId) {
        if (originType == null || originId == null) {
            return Optional.empty();
        }
        return switch (originType) {
            case INCOMING_PAYMENT ->
                jdbc.sql("""
                            SELECT rail_transaction_id FROM payments.incoming_payments
                            WHERE organization_id = :organizationId AND id = :id""")
                        .param("organizationId", organizationId)
                        .param("id", originId)
                        .query(String.class)
                        .optional();
            case PAYMENT_RETURN ->
                identifier(jdbc.sql("""
                            SELECT id FROM payments.payment_returns WHERE organization_id = :organizationId AND id = :id""")
                        .param("organizationId", organizationId)
                        .param("id", originId)
                        .query(UUID.class)
                        .optional());
            case PAYMENT_REFUND ->
                identifier(jdbc.sql("""
                            SELECT id FROM payments.payment_refunds WHERE organization_id = :organizationId AND id = :id""")
                        .param("organizationId", organizationId)
                        .param("id", originId)
                        .query(UUID.class)
                        .optional());
            case HOLD ->
                identifier(jdbc.sql("""
                            SELECT id FROM payments.payment_returns WHERE organization_id = :organizationId AND hold_id = :id
                            UNION ALL
                            SELECT id FROM payments.payment_refunds WHERE organization_id = :organizationId AND hold_id = :id
                            LIMIT 1""")
                        .param("organizationId", organizationId)
                        .param("id", originId)
                        .query(UUID.class)
                        .optional());
            default -> Optional.empty();
        };
    }

    /** The identifier of a return or a refund before the rail: its own identifier without hyphens. */
    static String returnIdentifier(UUID id) {
        return id.toString().replace("-", "");
    }

    private static Optional<String> identifier(Optional<UUID> id) {
        return id.map(RailReferenceLookup::returnIdentifier);
    }
}
